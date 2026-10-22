package io.github.Ling.create_sequenced_mechanical_arm.sequencedarm;

import java.util.Map;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;

import io.github.Ling.create_sequenced_mechanical_arm.Create_sequenced_mechanical_arm;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * 彩蛋「自给自足」：<b>一条曲柄 + 一条臂，臂摇曲柄、曲柄带臂</b>。
 *
 * <h2>为什么这套装置能成立（数值都来自 Create 源码，不是估的）</h2>
 * <ul>
 *   <li>容量 = 基数 × |动力源<u>自己</u>的转速|（{@code KineticNetwork.getActualCapacityOf:165-167}）；</li>
 *   <li>消耗 = 基数 × |负载<u>自己</u>的转速|（{@code getActualStressOf:169-171}）；</li>
 *   <li>手摇曲柄被<b>我们的臂</b>摇着时基数 {@link ArmCrankBoost#ARM_CAPACITY_BASE} = 16
 *       ⇒ 16 × 32 rpm = <b>512 SU</b>；</li>
 *   <li>臂的基数 {@link ArmCrankBoost#ARM_STRESS_IMPACT} = 2 ⇒ 在 256 rpm 时正好吃满 512；</li>
 *   <li>过载的严格条件是 {@code capacity < stress}（{@code KineticBlockEntity:269}），
 *       <b>等号是合法的</b> —— 所以"刚好 100% 满载"不会掉。</li>
 * </ul>
 * 256 rpm 用三段 2 倍齿轮就能从曲柄的 32 rpm 上取到，不需要转速控制器。
 *
 * <h2>判据为什么这么写</h2>
 * 用户的原话是"一个应力网络里面的应力源只有一个曲柄，消耗应力的只有一个可编程动力臂"，
 * 所以直接读网络的账本，而不是猜：
 * <ul>
 *   <li>{@code network.sources}：<b>容量 > 0</b> 的项必须只有一条手摇曲柄，且它此刻正被我们的臂摇着
 *       （{@code inUse > 0} + {@link ArmCrankBoost} 的标记）。容量 = 0 的项放行 ——
 *       转速控制器就是这种（{@code AllBlocks} 里它只有 {@code setNoImpact()}，不提供容量），
 *       它只是个变速器，不算动力源；</li>
 *   <li>{@code network.members}：<b>影响 > 0</b> 的项必须只有这条臂。轴 / 齿轮 / 齿轮箱 / 转速控制器
 *       全是 {@code setNoImpact()}，天然被这条判据放过 —— 所以"中间串了齿轮"不影响判定；</li>
 *   <li>臂自己在转且不低于 {@link #MIN_RPM}、且没过载。</li>
 * </ul>
 *
 * <h2>为什么不判定"是谁发的成就"以外的东西</h2>
 * 只要上面成立，那条曲柄就<b>不可能</b>是被玩家手摇的（玩家手摇不会打上臂的标记），
 * 也就是说这条臂确实在给自己供能。这比"扫一遍程序里有没有『使用曲柄』那条指令"更难伪造，
 * 也不依赖程序内容（玩家怎么写循环是他们的事）。
 */
public final class SelfSufficiency {

	private static final Logger LOGGER = LogUtils.getLogger();

	/** 成就 id（{@code data/create_sequenced_mechanical_arm/advancement/self_sufficient.json}）。 */
	public static final String ADVANCEMENT = "self_sufficient";

	/** 成就判据名，必须与 JSON 里那个 criterion 的键一致。 */
	private static final String CRITERION = "self_sufficient";

	/**
	 * 触发所需的最低转速（rpm）。
	 *
	 * <p>200 是"贴着满载点"的下限而不是精确的 256：臂的实际速度由玩家用几段齿轮决定
	 * （256 是 8 倍；用 4 段就是 512、会被 512 SU 的容量压成过载 —— 那时臂自己就停了，
	 * 根本走不到这里）。留一点余量是为了不把"刚好差两转"的巧合算成失败。
	 */
	public static final float MIN_RPM = 200f;

	/** 成就颁发半径（格）：搭好站在旁边看它转起来的人就是拿到成就的人。 */
	public static final double AWARD_RADIUS = 16;

	/** 每 20 tick 至多颁发一次（{@code award} 本身幂等，这里只是省掉每 tick 的玩家搜索）。 */
	private static final int AWARD_INTERVAL = 20;

	/**
	 * 节流初值：{@code -AWARD_INTERVAL} = "开局就可以颁"。
	 *
	 * <p>⚠️ <b>绝不能</b>用 {@code Long.MIN_VALUE}：判据是 {@code gameTime - lastAwardTick >= AWARD_INTERVAL}，
	 * 而"一个正的 gameTime 减去 {@code Long.MIN_VALUE}"会<b>溢出成负数</b> ⇒ 永远小于 20 ⇒ 一次都不颁发，
	 * 连 {@code lastAwardTick} 都不会被更新（它只在通过判据之后才写）。
	 * 用户实测"/sma info 显示这一 tick 成立，却拿不到成就"就是这一条。
	 * 单独抽成常量是为了让自检能直接断言它（{@code SequencedArmSelfTest.checkSelfSufficiency}）。
	 */
	static final long THROTTLE_INITIAL = -AWARD_INTERVAL;

	private static long lastAwardTick = THROTTLE_INITIAL;

	/** 只在第一次找不到进度时留一行日志，别把日志刷满。 */
	private static boolean missingAdvancementLogged;

	/** 上一次"条件成立但附近没人"的日志时间（每 20 秒至多一行）。 */
	private static long lastNoPlayerLogTick = -AWARD_INTERVAL * 20;

	private SelfSufficiency() {
	}

	/**
	 * 由 {@link SequencedArmBlockEntity#tick()} 每 tick 调。
	 *
	 * <p>⚠️ <b>必须每 tick 看，不能按 20 tick 采样</b>（第一版就是按 20 tick 采样 + 按坐标错相位，
	 * 用户实测"能持续运行却拿不到成就"）：判据里有两条是<b>瞬时</b>的 ——
	 * 曲柄的 {@code inUse} 只有 10 tick、我们的加成标记窗口也只有 10 tick。
	 * 20 tick 采一次，约有一半概率整段采样都落在窗口外；再叠加"相位按坐标算成负数就永不相等"那个坑，
	 * 结果就是永远不成立。
	 *
	 * <p>代价可控：{@link #explain} 先把最便宜的三条（有网络 / 转速 / 过载）过一遍，
	 * 只有真到"一条自驱的臂在转"才会去遍历网络账本。
	 */
	public static void tick(SequencedArmBlockEntity arm) {
		if (!(arm.getLevel() instanceof ServerLevel level))
			return;
		if (explain(arm) != null)
			return;
		if (!awardWindowOpen(level.getGameTime(), lastAwardTick))
			return;
		lastAwardTick = level.getGameTime();
		award(level, arm);
	}

	/**
	 * 颁发的节流判据：离上一次尝试是否已经过去 {@link #AWARD_INTERVAL} tick。
	 *
	 * <p>为什么把 {@code last} 做成参数：这条式子踩过一个<b>静默</b>的坑 —— 初值写成
	 * {@code Long.MIN_VALUE} 时，{@code gameTime - Long.MIN_VALUE} 会<b>溢出成负数</b>，
	 * 于是"永远还没到下一次"，一次都不颁发（用户实测"显示成立却拿不到成就"）。
	 * 抽成纯函数，自检就能直接喂 {@code Long.MIN_VALUE} 反证它。
	 */
	static boolean awardWindowOpen(long gameTime, long last) {
		return gameTime - last >= AWARD_INTERVAL;
	}

	/** 判据是否成立。 */
	static boolean isSelfSufficient(SequencedArmBlockEntity arm) {
		return explain(arm) == null;
	}

	/**
	 * 判据本体：{@code null} = 成立；否则是<b>哪一条不满足</b>的一句话。
	 *
	 * <p>为什么返回原因而不是布尔：这套装置"差一点点"的样子和"完全不对"的样子在游戏里一模一样
	 * （都在转、都没有成就）。把原因串出来，{@code /sma info} 就能当场回答玩家"我还差哪一步"——
	 * 本轮用户正是卡在这里（创造马达还挂在同一张网络上，导致"动力源不只曲柄"）。
	 */
	static String explain(SequencedArmBlockEntity arm) {
		if (!arm.hasNetwork())
			return "这条臂不在任何动力网络上";
		if (arm.getSpeed() == 0)
			return "臂没在转";
		if (Math.abs(arm.getSpeed()) < MIN_RPM)
			return "臂转速 " + Math.abs(arm.getSpeed()) + " rpm 低于触发线 " + MIN_RPM;
		if (arm.isOverStressed())
			return "网络过载（容量撑不住这条臂）";

		KineticNetwork network = arm.getOrCreateNetwork();		// ① 唯一提供容量的动力源 = 此刻正被我们的臂摇着的手摇曲柄
		boolean hasCrank = false;
		for (Map.Entry<KineticBlockEntity, Float> source : network.sources.entrySet()) {
			if (source.getValue() <= 0f)
				continue; // 转速控制器之类：只变速不供能
			if (!(source.getKey() instanceof HandCrankBlockEntity crank))
				return "动力源不只手摇曲柄：还有 " + source.getKey()
					.getClass()
					.getSimpleName() + "（创造马达 / 风车轴承 / 水车也算）";
			if (crank.inUse <= 0)
				return "手摇曲柄没在转（不是被臂摇着的那一瞬间）";
			if (!ArmCrankBoost.isBoosted(crank.getLevel(), crank.getBlockPos()))
				return "这只手摇曲柄的容量没走臂摇加成（标记不在窗口内）";
			if (hasCrank)
				return "手摇曲柄不止一台（第二台在 " + crank.getBlockPos()
					.toShortString() + "）";
			hasCrank = true;
		}
		if (!hasCrank)
			return "网络里没有提供容量的动力源";

		// ② 唯一吃应力的负载 = 这条臂
		for (Map.Entry<KineticBlockEntity, Float> member : network.members.entrySet()) {
			if (member.getValue() <= 0f)
				continue; // 轴 / 齿轮 / 齿轮箱 / 转速控制器：0 影响，放行
			if (member.getKey() != arm)
				return "还有别的装置在分摊容量：" + member.getKey()
					.getClass()
					.getSimpleName() + " @ " + member.getKey()
						.getBlockPos()
						.toShortString();
		}
		return null;
	}

	/** 颁给触发瞬间 {@link #AWARD_RADIUS} 格内最近的玩家（用户选的方案）。 */
	private static void award(ServerLevel level, SequencedArmBlockEntity arm) {
		AdvancementHolder holder = level.getServer()
			.getAdvancements()
			.get(ResourceLocation.fromNamespaceAndPath(Create_sequenced_mechanical_arm.MODID, ADVANCEMENT));
		if (holder == null) {
			if (!missingAdvancementLogged) {
				missingAdvancementLogged = true;
				LOGGER.error("[selfsufficient] 找不到进度 {}/{} —— 数据包没加载到，这个彩蛋不会颁发",
					Create_sequenced_mechanical_arm.MODID, ADVANCEMENT);
			}
			return;
		}
		var pos = arm.getBlockPos();
		// 自己挑最近的玩家，而不是 getNearestPlayer(..., creativePlayers)：
		// 那个布尔的名字与语义是反的（EntityGetter:107-109：false ⇒ NO_SPECTATORS，即**包含**创造玩家）。
		// 创造模式恰好是搭这套装置最常用的模式，用一个直观的过滤条件，不去赌它的命名。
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
			if (level.getGameTime() - lastNoPlayerLogTick >= AWARD_INTERVAL * 20) {
				lastNoPlayerLogTick = level.getGameTime();
				LOGGER.info("[selfsufficient] 臂 {} 已满足条件，但 {} 格内没有玩家，等有人靠近再颁",
					pos.toShortString(), (int) AWARD_RADIUS);
			}
			return;
		}
		nearest.getAdvancements()
			.award(holder, CRITERION);
		LOGGER.info("[selfsufficient] 已把「自给自足」颁给 {}（臂 {}）", nearest.getGameProfile()
			.getName(), pos.toShortString());
	}
}
