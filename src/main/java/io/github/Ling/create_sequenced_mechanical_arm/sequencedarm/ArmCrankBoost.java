package io.github.Ling.create_sequenced_mechanical_arm.sequencedarm;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 「臂自己摇的手摇曲柄」这一个状态（彩蛋「自给自足」的数值核心）。
 *
 * <h2>为什么需要它</h2>
 * 用户的想法：一条曲柄 + 一条臂，臂摇曲柄、曲柄带臂，臂永远不用外部供能。
 * 但 Create 的应力账本是这个形状（{@code KineticNetwork:165-175}）：
 * <pre>
 * 容量 = Σ 基数 × |该动力源<u>自己</u>的转速|       // 曲柄自己永远是 32 rpm
 * 消耗 = Σ 基数 × |该负载<u>自己</u>的转速|         // 变速只抬高这一侧
 * </pre>
 * 手摇曲柄的容量基数 {@code AllBlocks:649 = 8.0}、自身转速 {@code HandCrankBlock:54 = 32}
 * ⇒ 原版 8 × 32 = <b>256 SU</b>。而 {@link #ARM_STRESS_IMPACT} = 2 SU/rpm 的臂在 256 rpm 要 512 SU
 * ⇒ 原版曲柄带不动「给自己供能」这件事。所以：<b>当这只曲柄正被我们的臂摇着</b>时，
 * 把它的容量基数从 8 提到 {@link #ARM_CAPACITY_BASE}（16 ⇒ 512 SU @ 32 rpm），刚好等于
 * 臂在 256 rpm 时的消耗 —— 100% 满载、零余量，正是彩蛋要的那种"刚刚好"。
 * 玩家自己手摇仍是原版 256 SU（用户选的：只在被臂摇时加成，不动 Create 的平衡）。
 *
 * <h2>为什么是"窗口"而不是持久标记</h2>
 * 曲柄每次被摇只续 {@code inUse = 10} tick（{@code HandCrankBlockEntity:45,93-100}），
 * 窗口一过它就停、网络散架、臂的转速归零。所以标记也只活这么久 —— 判据天然与
 * "它现在是不是真的在被臂摇"对齐，不需要额外的清理逻辑。
 *
 * <h2>为什么有客户端那一份</h2>
 * 容量是在<b>两端</b>各算一次的：服务端算账（{@code notifyStressCapacityChange}），
 * 客户端算护目镜上那一行"该装置提供的容量"（{@code GeneratingKineticBlockEntity:62-76}）。
 * 只改服务端的话，玩家戴着护目镜看曲柄会读到 256、而网络实际是 512 —— 数字对不上就等于撒谎。
 * 所以曲柄同步包（{@code HandCrankSyncMixin} 写一个布尔进去）会把这一份标记也送到客户端。
 */
public final class ArmCrankBoost {

	/**
	 * 被臂摇时曲柄的容量基数（SU/rpm）。
	 *
	 * <p>16 × 32 rpm = <b>512 SU</b>；臂 {@code 2 SU/rpm} 在 <b>256 rpm</b> 正好吃满 512。
	 * 为什么不用 410/205：齿轮比只有 2 的幂（32/64/128/256/512），205 rpm 靠纯齿轮凑不出来，
	 * 必须挂一个转速控制器；而 256 rpm 用三段 2 倍齿轮就到，且臂一次移动只要 4 tick
	 *（{@code SequencedArmBlockEntity.tickMovementProgress}：{@code 1024/rpm} tick/次），
	 * 稳稳待在曲柄的 10 tick 窗口里。用户选的也是这一档。
	 */
	public static final float ARM_CAPACITY_BASE = 16f;

	/** 臂自己的应力消耗（SU/rpm，{@code BlockStressValues.IMPACTS} 那一份基数的值）。 */
	public static final float ARM_STRESS_IMPACT = 2f;

	/** 加成窗口：等于曲柄自身的 {@code inUse} 时长。窗口外一律按原版算。 */
	public static final int WINDOW_TICKS = 10;

	/** 曲柄同步包里的键（{@code HandCrankSyncMixin} 写/读，只在 clientPacket 那一趟里出现）。 */
	public static final String SYNC_KEY = "SequencedArmCrankBoost";

	/** pos → 最后一次"被臂摇"的游戏时间。两端各存一份（见类注释）。 */
	private static final Map<GlobalPos, Long> MARKED = new HashMap<>();

	private ArmCrankBoost() {
	}

	/** 记一笔：这条曲柄刚被我们的臂摇了（服务端），或服务端说它现在被臂摇着（客户端）。 */
	public static void mark(@Nullable Level level, BlockPos pos) {
		if (level == null)
			return;
		long now = level.getGameTime();
		MARKED.put(GlobalPos.of(level.dimension(), pos.immutable()), now);
		// 顺手清过期项：玩家到处摇曲柄时这张表不该无限长（每次 mark 一趟线性扫描，条目数极小）
		for (Iterator<Map.Entry<GlobalPos, Long>> it = MARKED.entrySet()
			.iterator(); it.hasNext();) {
			if (now - it.next()
				.getValue() > WINDOW_TICKS * 4)
				it.remove();
		}
	}

	/** 客户端收到"这一拍没被臂摇"：立刻作废，别让护目镜继续按 512 显示。 */
	public static void unmark(@Nullable Level level, BlockPos pos) {
		if (level == null)
			return;
		MARKED.remove(GlobalPos.of(level.dimension(), pos));
	}

	/** 这条曲柄现在算不算"被臂摇着"（窗口内）。{@code level} 为空一律 false。 */	public static boolean isBoosted(@Nullable Level level, BlockPos pos) {
		if (level == null)
			return false;
		Long at = MARKED.get(GlobalPos.of(level.dimension(), pos));
		return at != null && level.getGameTime() - at <= WINDOW_TICKS;
	}

	/**
	 * 收尾：<b>没真的转起来就把标记撤掉</b>。
	 *
	 * <p>为什么要有这一步：标记是按窗口自然过期的（10 tick），而"臂按了这台曲柄、但它其实没被摇起来"
	 * 的情况是存在的（保护插件拒了、手上拿着东西被潜行挡了、目标在事件里被别的模组吃掉…）。
	 * 那种情况下留着标记，随后 10 tick 内<b>别的玩家</b>手摇同一台曲柄会被误加成 —— 这正是用户
	 * 明确不要的（"只有被可编程动力臂摇的时候"）。
	 *
	 * <p>转起来了就留着：由 mixin 那边配合 {@code inUse > 0} 判"此刻正被摇着"，窗口过期即失效。
	 */
	public static void settle(Level level, BlockPos pos) {
		if (level.getBlockEntity(pos) instanceof HandCrankBlockEntity crank && crank.inUse > 0)
			return;
		unmark(level, pos);
	}

	/** 自检用：这条曲柄现在是被臂摇着的吗（不判窗口，只看有没有标记）。 */
	static boolean isMarked(@Nullable Level level, BlockPos pos) {
		return level != null && MARKED.containsKey(GlobalPos.of(level.dimension(), pos));
	}

	/** 自检/换世界用：整表清空。 */
	static void clear() {
		MARKED.clear();
	}

	// ————————————————————————— 与曲柄方块的接驳 —————————————————————————

	/**
	 * 这一格是不是<b>手摇曲柄</b>。
	 *
	 * <p>按注册名精确比对，而不是 {@code instanceof HandCrankBlock}：铜阀柄用的是同一个方块实体类型
	 *（{@code HandCrankBlockEntity:117-120} 的 {@code getStressConfigKey} 同时认
	 * {@code COPPER_VALVE_HANDLE}），但阀柄是拧阀门的、不是动力源，不该被这条加成碰到。
	 *
	 * <p>为什么不用 {@code AllBlocks.HAND_CRANK}：registrate 的 {@code BlockEntry} 不在编译期
	 * classpath 上（本工程对 Create 只依赖 api/正式类的可见面），所以走方块注册表查 ——
	 * 与 {@code ArmPointTransfer} 里那个"惰性载体"是同一个原因。
	 */
	public static boolean isHandCrank(BlockState state) {
		return state.is(BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", "hand_crank")));
	}

	/**
	 * 摇成功之后补一次容量重算。
	 *
	 * <p><b>为什么必须补</b>：{@code HandCrankBlockEntity.turn()} 只在"原来没在转 / 方向翻转"时才调
	 * {@code updateGeneratedRotation()}（{@code :42-48}），而容量是那一趟里重算的。于是"玩家先手摇起来、
	 * 臂紧接着在同一窗口里接手"这一下<b>不会</b>重算 —— 网络里留着的仍是原版 8（256 SU），
	 * 臂按 256 rpm 要吃 512 ⇒ 当场过载停机 ⇒ 臂转速归零 ⇒ 再也摇不动，只能玩家来救。
	 * 这一行把那个冷启动陷阱抹平：摇成功就显式把这只曲柄的容量换成加成值。
	 */
	public static void refreshCapacity(Level level, BlockPos pos) {
		if (!(level.getBlockEntity(pos) instanceof HandCrankBlockEntity crank))
			return;
		if (crank.inUse <= 0 || !crank.hasNetwork())
			return;
		crank.getOrCreateNetwork()
			.updateCapacityFor(crank, ARM_CAPACITY_BASE);
	}
}
