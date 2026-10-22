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
import net.minecraft.world.entity.player.Player;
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

	/** 每 20 tick 查一次（足够快，又不至于把账本遍历挂到每 tick）。 */
	private static final int CHECK_INTERVAL = 20;

	/** 只在第一次颁发失败时留一行日志，别把日志刷满。 */
	private static boolean missingAdvancementLogged;

	private SelfSufficiency() {
	}

	/** 由 {@link SequencedArmBlockEntity#tick()} 每 tick 调，内部自己节流。 */
	public static void tick(SequencedArmBlockEntity arm) {
		if (!(arm.getLevel() instanceof ServerLevel level))
			return;
		// 按方块坐标错开相位：一堆臂不该在同一条 tick 上一起遍历网络账本
		long phase = arm.getBlockPos()
			.asLong() % CHECK_INTERVAL;
		if (Math.floorMod(level.getGameTime(), CHECK_INTERVAL) != phase)
			return;
		if (!isSelfSufficient(arm))
			return;
		award(level, arm);
	}

	/** 判据本体（纯查询，不改任何状态 —— 自检可以直接喂真实网络来反证）。 */
	static boolean isSelfSufficient(SequencedArmBlockEntity arm) {
		if (!arm.hasNetwork() || arm.getSpeed() == 0)
			return false;
		if (Math.abs(arm.getSpeed()) < MIN_RPM)
			return false;
		if (arm.isOverStressed())
			return false;

		KineticNetwork network = arm.getOrCreateNetwork();
		// ① 唯一提供容量的动力源 = 此刻正被我们的臂摇着的手摇曲柄
		boolean hasCrank = false;
		for (Map.Entry<KineticBlockEntity, Float> source : network.sources.entrySet()) {
			if (source.getValue() <= 0f)
				continue; // 转速控制器之类：只变速不供能
			if (!(source.getKey() instanceof HandCrankBlockEntity crank))
				return false; // 别的动力源（风车轴承 / 水车 / 电机 / 创造马达…）
			if (crank.inUse <= 0 || !ArmCrankBoost.isBoosted(crank.getLevel(), crank.getBlockPos()))
				return false; // 被玩家手摇，或者已经停了
			if (hasCrank)
				return false; // 第二条曲柄也算外部助力
			hasCrank = true;
		}
		if (!hasCrank)
			return false;

		// ② 唯一吃应力的负载 = 这条臂
		for (Map.Entry<KineticBlockEntity, Float> member : network.members.entrySet()) {
			if (member.getValue() <= 0f)
				continue; // 轴 / 齿轮 / 齿轮箱 / 转速控制器：0 影响，放行
			if (member.getKey() != arm)
				return false; // 还有别的东西在分摊这份容量
		}
		return true;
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
		Player nearest = level.getNearestPlayer(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, AWARD_RADIUS, false);
		if (!(nearest instanceof ServerPlayer player))
			return; // 没人在旁边看：不颁发，等下一次（条件还在的话 1 秒后再查）
		player.getAdvancements()
			.award(holder, CRITERION);
	}
}
