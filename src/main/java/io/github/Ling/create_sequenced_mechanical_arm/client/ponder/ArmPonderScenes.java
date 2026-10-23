package io.github.Ling.create_sequenced_mechanical_arm.client.ponder;

import com.simibubi.create.foundation.ponder.CreateSceneBuilder;

import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmAngleTarget;
import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmBlockEntity;

import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.foundation.PonderScene;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/**
 * 「它怎么把东西从这只置物台搬到那只」这一个思索场景。
 *
 * <p><b>思索是什么</b>：一份 {@code .nbt} 结构 + 一条指令时间线，在一份假世界（{@code PonderLevel}）里
 * 放电影。假世界里没有 tick、没有玩家、没有服务端，我们自己的程序解释器也不会跑 ——
 * 所以**这里每一帧都是我们写出来的**，不是真机录屏（详见 {@code docs/ponder.md}）。
 *
 * <p><b>坐标从哪来</b>：{@code .nbt} 被 {@code placeInWorld(level, BlockPos.ZERO, ..)} 放到原点，
 * 于是场景坐标 = 导出后的归一化坐标，{@code y = 0} 就是底板那一层。下面三个常量与
 * {@code docs/ponder.md} 里那张摆法图一一对应；你按图摆、按图框选导出，这里就不用改。
 */
public class ArmPonderScenes {

	/** 场景 id。**同时**是 {@code assets/<modid>/ponder/<id>.nbt} 的文件名和文案键的中段，三处必须一致。 */
	public static final String SCENE_ID = "arm_transfer";

	/**
	 * 本场景会用到几条文案（{@code text_1 .. text_N}）。
	 *
	 * <p>为什么要有这个数：文案键的编号是 {@code showText().text()} 的**调用顺序**自增
	 * （ponder {@code PonderScene:404-417}），多一条少一条都不会报错，只会安静地错位。
	 * 自检拿它盯着两头：前 N 条必须都在，第 N+1 条必须不在。
	 */
	public static final int TEXT_COUNT = 13;

	// ——— 摆法（与 docs/ponder.md 的图一致）———
	public static final int PLATE_SIZE = 5;
	public static final BlockPos ARM_AT = new BlockPos(2, 1, 2);
	/** 取件口（输入）：东侧那只置物台。 */
	public static final BlockPos PICKUP_AT = new BlockPos(4, 1, 2);
	/** 放件口（输出）：西侧那只置物台。 */
	public static final BlockPos DROPOFF_AT = new BlockPos(0, 1, 2);
	/**
	 * 动力：竖直轴小齿轮，贴在臂的南侧一格。
	 *
	 * <p>为什么是"旁边的齿轮"而不是"传动轴"：臂的转轴是竖直的（{@code getRotationAxis} = Y，
	 * {@code SequencedArmBlock:103-105}），而 {@code KineticBlock.hasShaftTowards} 默认 false
	 * （Create 6.0.10 {@code KineticBlock:51-53}）—— 我们跟 Create 原版 {@code ArmBlock} 一样只实现
	 * {@code ICogWheel}，**靠相邻齿轮取力**（自家类注释 `:58-60` 已经写过这一条）。
	 */
	public static final BlockPos COG_AT = new BlockPos(2, 1, 3);
	/** 齿轮自己的输入：创造马达扣在齿轮正上方（同轴）。横向塞马达是不啮合的。 */
	public static final BlockPos MOTOR_AT = new BlockPos(2, 2, 3);
	/** 场景里演示的转速。32 转/分 ⇒ 一次移动 1024 / 32 = 32 tick。 */
	public static final int RPM = 32;

	/** 一次摆动花几 tick。真机是 {@code 1024 / |转速|}（32 转/分 ⇒ 32 tick），这里取同一个数。 */
	private static final int SWING_TICKS = 32;

	private ArmPonderScenes() {}

	public static void transfer(SceneBuilder builder, SceneBuildingUtil util) {
		CreateSceneBuilder scene = new CreateSceneBuilder(builder);
		scene.title(SCENE_ID, "Moving items from one depot into another");
		scene.configureBasePlate(0, 0, PLATE_SIZE);
		scene.showBasePlate();

		BlockPos arm = ARM_AT;
		BlockPos pickup = PICKUP_AT;
		BlockPos dropoff = DROPOFF_AT;
		BlockPos cog = COG_AT;
		BlockPos motor = MOTOR_AT;
		ItemStack cargo = new ItemStack(Items.COPPER_INGOT);

		// 1) 臂登场：先讲清楚它"不是自己找活的"
		scene.idle(20);
		scene.world()
			.showSection(util.select()
				.position(arm), Direction.DOWN);
		scene.idle(10);
		scene.overlay()
			.showText(70)
			.attachKeyFrame()
			.colored(PonderPalette.WHITE)
			.text("This arm does not look for work on its own - it works through the operation table, entry by entry")
			.pointAt(util.vector()
				.blockSurface(arm, Direction.WEST))
			.placeNearTarget();
		scene.idle(80);

		// 2) 两只置物台：蓝 = 取件口，黄 = 放件口
		scene.world()
			.showSection(util.select()
				.position(pickup), Direction.DOWN);
		scene.idle(10);
		scene.overlay()
			.showText(50)
			.colored(PonderPalette.INPUT)
			.text("The blue depot acts as the pickup point")
			.pointAt(util.vector()
				.blockSurface(pickup, Direction.NORTH))
			.placeNearTarget();
		scene.idle(60);

		scene.world()
			.showSection(util.select()
				.position(dropoff), Direction.DOWN);
		scene.idle(10);
		scene.overlay()
			.showText(50)
			.colored(PonderPalette.OUTPUT)
			.text("The yellow depot acts as the drop-off point")
			.pointAt(util.vector()
				.blockSurface(dropoff, Direction.NORTH))
			.placeNearTarget();
		scene.idle(60);

		// 3) 取件口上放一件货 ⇒ 臂转过去、伸手、拿走
		scene.world()
			.createItemOnBeltLike(pickup, Direction.SOUTH, cargo);
		scene.idle(20);
		scene.overlay()
			.showText(60)
			.attachKeyFrame()
			.text("Once something sits on the pickup depot, the arm turns and reaches for it")
			.pointAt(util.vector()
				.topOf(pickup))
			.placeNearTarget();
		scene.idle(20);

		scene.addInstruction(new ArmSwingInstruction(arm, depotPose(arm, pickup), SWING_TICKS));
		scene.idle(SWING_TICKS);
		scene.world()
			.removeItemsFromBelt(pickup);
		// 直接写字段而不是 setHeldItem：那个方法会 markProgramDirty -> setChanged/sendData，
		// 在一个假世界（PonderLevel）里既没有存档也没有网络，只会白跑一趟。
		scene.addInstruction(s -> withArm(s, arm, be -> be.heldItem = cargo.copy()));
		scene.idle(10);
		scene.overlay()
			.showText(60)
			.colored(PonderPalette.INPUT)
			.text("While it travels, the item is held in the claw")
			.pointAt(util.vector()
				.topOf(pickup)
				.add(0, 0.5, 0))
			.placeNearTarget();
		scene.idle(40);

		// 4) 转到放件口、松手
		scene.addInstruction(new ArmSwingInstruction(arm, depotPose(arm, dropoff), SWING_TICKS));
		scene.idle(SWING_TICKS);
		scene.world()
			.createItemOnBeltLike(dropoff, Direction.UP, cargo);
		scene.addInstruction(s -> withArm(s, arm, be -> be.heldItem = ItemStack.EMPTY));
		scene.idle(10);
		scene.overlay()
			.showText(60)
			.attachKeyFrame()
			.colored(PonderPalette.OUTPUT)
			.text("The yellow depot catches it - the trip is one full cycle")
			.pointAt(util.vector()
				.topOf(dropoff))
			.placeNearTarget();
		scene.idle(60);

		// 5) 收回：一次完整动作是「旋转 -> 伸出 -> 动手 -> 收回」，收回属于这一次
		scene.addInstruction(new ArmSwingInstruction(arm, SequencedArmAngleTarget.RESTING, SWING_TICKS));
		scene.idle(SWING_TICKS);
		scene.overlay()
			.showText(70)
			.attachKeyFrame()
			.text("One operation is: turn, reach out, act, then fold back - the fold back belongs to the same operation")
			.pointAt(util.vector()
				.blockSurface(arm, Direction.WEST))
			.placeNearTarget();
		scene.idle(80);

		// 6) 拿什么、放哪里来自操作表
		scene.overlay()
			.showText(80)
			.attachKeyFrame()
			.colored(PonderPalette.GREEN)
			.text("What to take and where to put it all lives in the operation table - right-click your own arm to edit it")
			.pointAt(util.vector()
				.blockSurface(arm, Direction.WEST))
			.placeNearTarget();
		scene.idle(90);

		// 7) 可以反复搬
		scene.overlay()
			.showText(70)
			.text("One arm can repeat this forever: pick here, drop there, then pick the next one")
			.pointAt(util.vector()
				.topOf(pickup))
			.placeNearTarget();
		scene.idle(80);

		// 8) 动力：**不吃传动轴**，只有相邻齿轮能带动它（转轴竖直）—— 这是最常被问错的一条
		scene.world()
			.showSection(util.select()
				.position(cog), Direction.DOWN);
		scene.idle(10);
		scene.overlay()
			.showText(80)
			.attachKeyFrame()
			.colored(PonderPalette.RED)
			.text("It does not take a shaft - only a cogwheel placed right next to it drives it, because its axis is vertical")
			.pointAt(util.vector()
				.topOf(cog))
			.placeNearTarget();
		scene.idle(90);

		// 9) 齿轮自己也要有输入：马达扣在它正上方（同轴），横向塞马达是不啮合的
		scene.world()
			.showSection(util.select()
				.position(motor), Direction.UP);
		scene.idle(10);
		scene.overlay()
			.showText(80)
			.attachKeyFrame()
			.text("The cogwheel needs input of its own: a motor sits right on top of it, on the same vertical axis")
			.pointAt(util.vector()
				.blockSurface(motor, Direction.NORTH))
			.placeNearTarget();
		scene.idle(90);

		// 真的让它转起来：只写 NBT 里的 Speed，渲染那边拿渲染时钟去乘（思索里没有 tick 也照样转）
		scene.world()
			.setKineticSpeed(util.select()
				.fromTo(cog, motor)
				.add(util.select()
					.position(arm)), RPM);
		scene.idle(20);
		scene.overlay()
			.showText(90)
			.attachKeyFrame()
			.colored(PonderPalette.GREEN)
			.text("Speed sets the pace: 1024 / RPM ticks per move - 32 RPM means 32 ticks, twice that is twice as fast")
			.pointAt(util.vector()
				.topOf(cog))
			.placeNearTarget();
		scene.idle(100);

		// 10) 断了动力就停手：它不会自己转起来
		scene.world()
			.setKineticSpeed(util.select()
				.fromTo(cog, motor)
				.add(util.select()
					.position(arm)), 0);
		scene.idle(20);
		scene.overlay()
			.showText(80)
			.colored(PonderPalette.RED)
			.text("Cut the rotation and it stops right there - the arm never spins itself up")
			.pointAt(util.vector()
				.blockSurface(arm, Direction.WEST))
			.placeNearTarget();
		scene.idle(90);
	}

	/**
	 * 置物台的取物姿态。
	 *
	 * <p>数值照 {@code AllArmInteractionPointTypes.DepotPoint}（Create 6.0.10 `:448-452`）：
	 * 取物点在台面**往上 14/16 格**，爪子朝下。用同一组数，教程里的手才停在真机会停的那个位置。
	 */
	private static SequencedArmAngleTarget depotPose(BlockPos arm, BlockPos depot) {
		Vec3 point = Vec3.atLowerCornerOf(depot)
			.add(.5, 14 / 16f, .5);
		return new SequencedArmAngleTarget(arm, point, Direction.DOWN, false);
	}

	private static void withArm(PonderScene scene, BlockPos arm, Consumer<SequencedArmBlockEntity> action) {
		if (scene.getWorld()
			.getBlockEntity(arm) instanceof SequencedArmBlockEntity be)
			action.accept(be);
	}
}
