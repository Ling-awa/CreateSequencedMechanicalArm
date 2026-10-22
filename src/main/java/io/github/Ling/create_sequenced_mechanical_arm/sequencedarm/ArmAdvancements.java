package io.github.Ling.create_sequenced_mechanical_arm.sequencedarm;

import java.util.HashMap;
import java.util.Map;

import com.mojang.logging.LogUtils;

import io.github.Ling.create_sequenced_mechanical_arm.Create_sequenced_mechanical_arm;
import io.github.Ling.create_sequenced_mechanical_arm.program.ArmProgram;
import io.github.Ling.create_sequenced_mechanical_arm.program.ArmProgramTask;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.slf4j.Logger;

/**
 * 本模组的进度树（用户设计的形状）：
 *
 * <pre>
 * create:mechanical_arm「飞转的手」          ← Create 本体
 *   └── program_hand「可编程的手」            ← 拿到一条可编程动力臂
 *         ├── well_thought「深思熟虑」        ← 臂里灌进 32 条以上的操作
 *         └── self_sufficient「自给自足」     ← 隐藏：臂摇曲柄、自己带自己
 * </pre>
 *
 * <h2>为什么全部用 {@code minecraft:impossible} + 代码颁发</h2>
 * 三张进度的触发条件都是<b>我们自己的状态</b>（背包里有没有那条臂 / 臂里有多少条操作 /
 * 一张动力学账本是否"只有一个曲柄一个臂"），原版与 Create 的 trigger 都表达不了。
 * 自定义 {@code CriterionTrigger} 要额外的注册表项 + Codec + 实例类，而这里没有一个条件是
 * "原版事件天然能测"的 —— 用 {@code impossible} 当占位符、由服务端在状态成立时
 * {@code ServerPlayerAdvancements#award} 是最省事且不容易错的做法（Create 自己也是这么干的，
 * 例如 {@code musical_arm}）。
 *
 * <h2>为什么"可编程的手"用背包扫描</h2>
 * "获得"这条进度的入口太多：合成 / 创造栏 / {@code /give} / 别的玩家丢过来 / 从臂里拆下来。
 * 与其给每条路都挂一个钩子（漏一条就有人拿不到），不如每 20 tick 看一次玩家背包里有就发 ——
 * 一次 36 格扫描，每秒一次，代价可以忽略。
 */
@EventBusSubscriber(modid = Create_sequenced_mechanical_arm.MODID)
public final class ArmAdvancements {

	private static final Logger LOGGER = LogUtils.getLogger();

	/** 拿到可编程动力臂（父节点 = Create 的「飞转的手」）。 */
	public static final String PROGRAM_HAND = "program_hand";
	/** 臂里灌进超过 {@link #DEEP_PLAN_ENTRIES} 条操作。 */
	public static final String WELL_THOUGHT = "well_thought";
	/** 隐藏：臂摇曲柄给自己供能（判据在 {@link SelfSufficiency}）。 */
	public static final String SELF_SUFFICIENT = "self_sufficient";

	/** 「深思熟虑」的门槛：操作的**总条数**（所有任务加在一起）。 */
	public static final int DEEP_PLAN_ENTRIES = 32;

	/** 颁发半径（格）：与自给自足同一个口径。 */
	public static final double AWARD_RADIUS = 16;

	/** 每个进度 id 上一次"没人可颁"的日志时间（每 20 秒至多一行）。 */
	private static final Map<String, Long> NO_PLAYER_LOGGED = new HashMap<>();

	private ArmAdvancements() {
	}

	// ————————————————————————— 事件：拿到那条臂 —————————————————————————

	@SubscribeEvent
	public static void onPlayerTick(PlayerTickEvent.Post event) {
		if (!(event.getEntity() instanceof ServerPlayer player))
			return;
		if (player.tickCount % 20 != 0)
			return; // 每秒一次就够
		if (!hasArm(player))
			return;
		awardTo(player, PROGRAM_HAND);
	}

	private static boolean hasArm(ServerPlayer player) {
		for (ItemStack stack : player.getInventory().items)
			if (stack.is(SequencedArmRegistration.SEQUENCED_ARM_ITEM.get()))
				return true;
		return player.getInventory()
			.offhand.get(0)
			.is(SequencedArmRegistration.SEQUENCED_ARM_ITEM.get());
	}

	// ————————————————————————— 臂的状态：深思熟虑 —————————————————————————

	/** 由 {@link SequencedArmBlockEntity#tick()} 每 tick 调，内部按 20 tick 节流。 */
	public static void tickArm(SequencedArmBlockEntity arm) {
		if (!(arm.getLevel() instanceof ServerLevel level))
			return;
		if (level.getGameTime() % 20 != 0)
			return;
		if (countEntries(arm.getProgram()) <= DEEP_PLAN_ENTRIES)
			return;
		awardNear(level, arm.getBlockPos(), WELL_THOUGHT);
	}

	/** 所有任务的操作条数之和（{@code 「深思熟虑」的门槛就是它}）。 */
	static int countEntries(ArmProgram program) {
		int total = 0;
		for (ArmProgramTask task : program.tasks)
			total += task.entries.size();
		return total;
	}

	// ————————————————————————— 颁发 —————————————————————————

	/** 直接给某个玩家发。进度未加载时记一次日志并返回 false。 */
	public static boolean awardTo(ServerPlayer player, String advancementId) {
		AdvancementHolder holder = holder(player.getServer(), advancementId);
		if (holder == null)
			return false;
		return player.getAdvancements()
			.award(holder, advancementId);
	}

	/**
	 * 发给 {@code pos} 周围 {@link #AWARD_RADIUS} 格内<b>最近的非旁观玩家</b>（用户选的方案）。
	 *
	 * <p>自己挑玩家而不是 {@code getNearestPlayer(..., creativePlayers)}：那个布尔的名字与语义是反的
	 * （{@code EntityGetter:107-109}：{@code false ⇒ NO_SPECTATORS}，即**包含**创造玩家），
	 * 而创造模式恰好是搭这些装置最常用的模式。
	 */
	public static boolean awardNear(ServerLevel level, net.minecraft.core.BlockPos pos, String advancementId) {
		AdvancementHolder holder = holder(level.getServer(), advancementId);
		if (holder == null)
			return false;
		Vec3 center = Vec3.atCenterOf(pos);
		ServerPlayer nearest = null;
		double best = AWARD_RADIUS * AWARD_RADIUS;
		for (ServerPlayer candidate : level.players()) {
			if (candidate.isSpectator())
				continue;
			double distance = candidate.distanceToSqr(center);
			if (distance <= best) {
				best = distance;
				nearest = candidate;
			}
		}
		if (nearest == null) {
			// 条件成立但没人在旁边：留一行日志，别让"差一个观众"看起来像"判据不对"
			long now = level.getGameTime();
			if (now - NO_PLAYER_LOGGED.getOrDefault(advancementId, -400L) >= 400) {
				NO_PLAYER_LOGGED.put(advancementId, now);
				LOGGER.info("[advancement] {} 条件成立，但 {} 格内没有玩家（臂 {}），等有人靠近再颁",
					advancementId, (int) AWARD_RADIUS, pos.toShortString());
			}
			return false;
		}
		boolean awarded = nearest.getAdvancements()
			.award(holder, advancementId);
		if (awarded)
			LOGGER.info("[advancement] 已把 {} 颁给 {}（{}）", advancementId, nearest.getGameProfile()
				.getName(), pos.toShortString());
		return awarded;
	}

	private static AdvancementHolder holder(MinecraftServer server, String advancementId) {
		AdvancementHolder holder = server.getAdvancements()
			.get(ResourceLocation.fromNamespaceAndPath(Create_sequenced_mechanical_arm.MODID, advancementId));
		if (holder == null)
			LOGGER.error("[advancement] 找不到进度 {}/{} —— 数据包没加载到，它永远颁不出去",
				Create_sequenced_mechanical_arm.MODID, advancementId);
		return holder;
	}

	/**
	 * 自检用：三张进度都在，<b>而且父节点正是设计的那一个</b>。
	 *
	 * <p>为什么值得单独断言：{@code parent} 写错时<b>不报错、不崩溃</b>，只是整棵子树静默不上树
	 * （玩家在进度界面里根本看不到这一项）。父节点 {@code create:mechanical_arm}（「飞转的手」）
	 * 还是 Create 的 id —— 上游一旦改名，我们这里就变成孤儿节点。
	 */
	static String selfCheck(MinecraftServer server) {
		ServerAdvancementManager manager = server.getAdvancements();
		ResourceLocation createArm = ResourceLocation.fromNamespaceAndPath("create", "mechanical_arm");
		if (manager.get(createArm) == null)
			return "找不到父进度 create:mechanical_arm（Create 改了 id？子树会变成孤儿）";
		ResourceLocation programHand = id(PROGRAM_HAND);
		String problem = expectParent(manager, programHand, createArm);
		if (problem != null)
			return problem;
		problem = expectParent(manager, id(WELL_THOUGHT), programHand);
		if (problem != null)
			return problem;
		problem = expectParent(manager, id(SELF_SUFFICIENT), programHand);
		if (problem != null)
			return problem;
		return "OK(可编程的手 → 飞转的手；深思熟虑 / 自给自足 → 可编程的手)";
	}

	private static String expectParent(ServerAdvancementManager manager, ResourceLocation id,
		ResourceLocation expected) {
		AdvancementHolder holder = manager.get(id);
		if (holder == null)
			return "缺进度 " + id;
		var parent = holder.value()
			.parent();
		if (parent.isEmpty())
			return id + " 没有父节点（会变成独立标签页）";
		if (!parent.get()
			.equals(expected))
			return id + " 的父节点是 " + parent.get() + "，应为 " + expected;
		return null;
	}

	private static ResourceLocation id(String advancementId) {
		return ResourceLocation.fromNamespaceAndPath(Create_sequenced_mechanical_arm.MODID, advancementId);
	}
}
