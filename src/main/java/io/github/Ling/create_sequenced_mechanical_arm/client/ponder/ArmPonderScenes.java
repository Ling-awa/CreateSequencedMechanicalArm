package io.github.Ling.create_sequenced_mechanical_arm.client.ponder;

import com.simibubi.create.foundation.ponder.CreateSceneBuilder;

import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmAngleTarget;
import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmBlockEntity;
import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmRegistration;

import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.TextElementBuilder;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.createmod.ponder.foundation.PonderScene;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/**
 * 「第一节：可编程动力臂的基本用法」这一个思索场景。
 *
 * <p><b>思索是什么</b>：一份 {@code .nbt} 结构 + 一条指令时间线，在一份假世界（{@code PonderLevel}）里
 * 放电影。假世界里没有 tick、没有玩家、没有服务端，我们自己的程序解释器也不会跑 ——
 * 所以**这里每一帧都是我们写出来的**，不是真机录像（详见 {@code docs/ponder.md}）。
 *
 * <p><b>手势与框的颜色不是编的</b>（全部落在实现里，写文案前先核过）：
 * <ul>
 *   <li>中键（选取方块）= 把卡上的录制原点设到指向的位置 —— {@code OperationTableHandler:347-357}；</li>
 *   <li>潜行右键 = 切换 录入 / 编辑 模式；编辑模式右键方块 = 开编辑器；录入模式右键方块 = 录一条
 *       —— {@code OperationTableHandler:394-414}；</li>
 *   <li>没设原点时录不进去（{@code card.need_origin}）—— {@code OperationTableHandler:443-447}；</li>
 *   <li><b>蓝框</b> = 原点（{@code 0x7FCDE0}）、<b>黄框</b> = 条目够得到、<b>红框</b> = 超出臂的活动范围
 *       —— {@code OperationTableHandler:258-301}（颜色取自 Create {@code ArmInteractionPoint:198-199}）。</li>
 * </ul>
 */
public class ArmPonderScenes {

	/** 场景 id。**同时**是 {@code assets/<modid>/ponder/<id>.nbt} 的文件名和文案键的中段，三处必须一致。 */
	public static final String SCENE_ID = "arm_basic";

	/**
	 * 本场景会用到几条文案（{@code text_1 .. text_N}）。
	 *
	 * <p>文案键的编号是 {@code showText().text()} 的**调用顺序**自增（ponder {@code PonderScene:404-417}），
	 * 多一条少一条都不会报错、只会安静地错位。本类的写法保证「一次 {@link #say} = 一个键」，
	 * 所以这个数就是 {@code say(...)} 的调用次数，自检拿它盯两头（前 N 条必须在，第 N+1 条必须不在）。
	 */
	public static final int TEXT_COUNT = 20;

	// ——— 摆法（与 docs/ponder.md 的图一致）———
	public static final int PLATE_SIZE = 5;
	public static final BlockPos ARM_AT = new BlockPos(2, 1, 2);
	/** 输入口（取出）：东侧那只置物台。 */
	public static final BlockPos PICKUP_AT = new BlockPos(4, 1, 2);
	/** 输出口（放入）：西侧那只置物台。 */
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
	/**
	 * 演示「红框 = 够不到」用的那只远置物台。
	 *
	 * <p>相对原点（臂）偏移 {@code (4, 0, 4)}，距离² = 32 &gt; 25（臂的范围取 Create 的
	 * {@code mechanicalArmRange} 默认 5 格，判据 {@code ProgramRuntime.offsetInArmRange}）⇒ 必然红。
	 * 它在底板之外，正好演示 Create 那套"结构可以有底板以外的部分"。
	 */
	public static final BlockPos FAR_AT = new BlockPos(6, 1, 6);
	/** 场景里演示的转速。32 转/分 ⇒ 一次移动 1024 / 32 = 32 tick。 */
	public static final int RPM = 32;

	/** 一次摆动花几 tick。真机是 {@code 1024 / |转速|}（32 转/分 ⇒ 32 tick），这里取同一个数。 */
	private static final int SWING_TICKS = 32;

	private ArmPonderScenes() {}

	public static void basic(SceneBuilder builder, SceneBuildingUtil util) {
		CreateSceneBuilder scene = new CreateSceneBuilder(builder);
		scene.title(SCENE_ID, "The basics of a programmable mechanical arm");
		scene.configureBasePlate(0, 0, PLATE_SIZE);
		scene.showBasePlate();
		scene.idle(20);

		ItemStack card = SequencedArmRegistration.OPERATION_TABLE.get()
			.getDefaultInstance();
		ItemStack copper = new ItemStack(Items.COPPER_INGOT);
		ItemStack iron = new ItemStack(Items.IRON_INGOT);

		BlockPos arm = ARM_AT;
		BlockPos pickup = PICKUP_AT;
		BlockPos dropoff = DROPOFF_AT;
		BlockPos cog = COG_AT;
		BlockPos motor = MOTOR_AT;
		BlockPos far = FAR_AT;

		Vec3 armFace = util.vector()
			.blockSurface(arm, Direction.WEST);
		Vec3 pickupFace = util.vector()
			.blockSurface(pickup, Direction.NORTH);
		Vec3 dropFace = util.vector()
			.blockSurface(dropoff, Direction.NORTH);
		Vec3 farFace = util.vector()
			.blockSurface(far, Direction.NORTH);
		Selection armSel = util.select()
			.position(arm);

		// —— 1. 臂 + 齿轮 + 马达登场：先讲动力怎么接（和他的第一节第 1 条对应）——
		scene.world()
			.showSection(armSel, Direction.DOWN);
		scene.idle(10);
		say(scene, 70, 80, "A programmable arm works like the mechanical arm, and takes its rotation the same way", armFace,
			PonderPalette.WHITE, true);

		scene.world()
			.showSection(util.select()
				.position(cog), Direction.DOWN);
		scene.idle(10);
		say(scene, 70, 80, "A small cogwheel with a vertical axis, placed right next to it, is enough to drive it",
			util.vector()
				.topOf(cog),
			PonderPalette.WHITE, false);

		scene.world()
			.showSection(util.select()
				.position(motor), Direction.UP);
		scene.idle(10);
		scene.world()
			.setKineticSpeed(util.select()
				.fromTo(cog, motor)
				.add(armSel), RPM);
		scene.idle(10);
		say(scene, 80, 90, "The cogwheel needs input of its own: a motor sits right on top of it",
			util.vector()
				.blockSurface(motor, Direction.NORTH),
			PonderPalette.WHITE, false);

		// —— 2. 齿轮、马达退场：接下来只讲臂本身与操作表 ——
		scene.world()
			.hideSection(util.select()
				.position(motor), Direction.UP);
		scene.world()
			.hideSection(util.select()
				.position(cog), Direction.UP);
		scene.idle(10);
		say(scene, 70, 80, "Unlike the mechanical arm, you place this one first and import its operations afterwards",
			armFace, PonderPalette.WHITE, true);

		scene.overlay()
			.showControls(armFace, Pointing.RIGHT, 60)
			.withItem(card);
		say(scene, 70, 80, "The operations live in an operation table - you edit and import them with it", armFace,
			PonderPalette.WHITE, false);

		scene.overlay()
			.showControls(armFace, Pointing.RIGHT, 50)
			.rightClick()
			.whileSneaking()
			.withItem(card);
		say(scene, 80, 95,
			"Sneak and right-click with the table to switch modes; in recording mode a right-click on a block adds one entry",
			armFace, PonderPalette.WHITE, false);

		// —— 3. 两只置物台登场，先讲"必须设原点" ——
		scene.world()
			.showSection(util.select()
				.position(pickup), Direction.DOWN);
		scene.idle(5);
		scene.world()
			.showSection(util.select()
				.position(dropoff), Direction.DOWN);
		scene.idle(10);
		say(scene, 80, 95, "Nothing can be recorded yet - middle-click the arm first, to put the origin on it", armFace,
			PonderPalette.RED, true);

		scene.overlay()
			.showControls(armFace, Pointing.RIGHT, 50)
			.showing(PonderGestures.middleClick())
			.withItem(card);
		scene.idle(7);
		scene.overlay()
			.showOutline(PonderPalette.INPUT, new Object(), armSel, 90);
		say(scene, 80, 95, "Middle-click with the table puts a blue box around the arm: that is the origin", armFace,
			PonderPalette.INPUT, false);

		say(scene, 85, 95,
			"Where the origin sits does not change the result: a target is the arm's position plus the recorded offset",
			armFace, PonderPalette.GREEN, false);

		// —— 先选「当前操作」：右键只负责把当前那一条录下来 ——
		scene.overlay()
			.showControls(armFace, Pointing.RIGHT, 50)
			.scroll()
			.withItem(card);
		say(scene, 80, 95,
			"Alt and the scroll wheel pick the current operation; a right-click records exactly that operation",
			armFace, PonderPalette.WHITE, false);

		// —— 输入口那一条：右键 + 黄框 ——
		scene.overlay()
			.showControls(pickupFace, Pointing.RIGHT, 40)
			.rightClick()
			.withItem(card);
		scene.idle(7);
		scene.overlay()
			.showOutline(PonderPalette.OUTPUT, new Object(), util.select()
				.position(pickup), 90);
		say(scene, 80, 95, "With take selected, right-click the input depot to record it", pickupFace,
			PonderPalette.OUTPUT, true);

		say(scene, 80, 95, "The yellow box shows where that relative coordinate actually lands in the world",
			pickupFace, PonderPalette.OUTPUT, false);

		// —— 红框：够不到 ——
		scene.world()
			.showSection(util.select()
				.position(far), Direction.DOWN);
		scene.idle(10);
		scene.overlay()
			.showOutline(PonderPalette.RED, new Object(), util.select()
				.position(far), 90);
		say(scene, 85, 95, "A red box means the entry is out of reach: too far from the origin for the arm", farFace,
			PonderPalette.RED, true);
		scene.world()
			.hideSection(util.select()
				.position(far), Direction.UP);
		scene.idle(10);

		// —— 输出口那一条 ——
		scene.overlay()
			.showControls(dropFace, Pointing.RIGHT, 40)
			.rightClick()
			.withItem(card);
		scene.idle(7);
		scene.overlay()
			.showOutline(PonderPalette.OUTPUT, new Object(), util.select()
				.position(dropoff), 90);
		say(scene, 80, 95, "Switch to deposit and do the same on the output depot", dropFace, PonderPalette.OUTPUT,
			true);

		// —— 录完就导入：用表右键臂（卡不被消耗，一张表能给多条臂）——
		scene.overlay()
			.showControls(armFace, Pointing.RIGHT, 50)
			.rightClick()
			.withItem(card);
		scene.idle(7);
		scene.overlay()
			.showOutline(PonderPalette.GREEN, new Object(), armSel, 70);
		say(scene, 85, 95, "Right-click the arm with the table to import these operations - the table itself is not consumed",
			armFace, PonderPalette.GREEN, true);

		// —— 4. 铜锭走一趟：取出 -> 存臂上 -> 放入 -> 收回 ——
		scene.world()
			.createItemOnBeltLike(pickup, Direction.SOUTH, copper);
		scene.idle(20);
		say(scene, 70, 80, "Once a copper ingot shows up on the input depot, the arm reaches for it",
			util.vector()
				.topOf(pickup),
			PonderPalette.INPUT, false);

		scene.addInstruction(new ArmSwingInstruction(arm, depotPose(arm, pickup), SWING_TICKS));
		scene.idle(SWING_TICKS);
		scene.world()
			.removeItemsFromBelt(pickup);
		// 直接写字段而不是 setHeldItem：那个方法会 markProgramDirty -> setChanged/sendData，
		// 在一个假世界（PonderLevel）里既没有存档也没有网络，只会白跑一趟。
		scene.addInstruction(s -> withArm(s, arm, be -> be.heldItem = copper.copy()));
		scene.idle(10);
		say(scene, 80, 90, "Whatever it picks up is kept inside the arm until it deposits it",
			util.vector()
				.topOf(arm),
			PonderPalette.GREEN, false);
		scene.addInstruction(new ArmSwingInstruction(arm, SequencedArmAngleTarget.RESTING, SWING_TICKS));
		scene.idle(SWING_TICKS);

		scene.addInstruction(new ArmSwingInstruction(arm, depotPose(arm, dropoff), SWING_TICKS));
		scene.idle(SWING_TICKS);
		scene.world()
			.createItemOnBeltLike(dropoff, Direction.UP, copper);
		scene.addInstruction(s -> withArm(s, arm, be -> be.heldItem = ItemStack.EMPTY));
		scene.addInstruction(new ArmSwingInstruction(arm, SequencedArmAngleTarget.RESTING, SWING_TICKS));
		scene.idle(SWING_TICKS);
		say(scene, 85, 95,
			"Then it reaches to the output depot and lets go - that is the deposit entry you just recorded",
			util.vector()
				.topOf(dropoff),
			PonderPalette.OUTPUT, false);

		// —— 5. 再来一块铁：它循环执行第一个任务 ——
		scene.world()
			.createItemOnBeltLike(pickup, Direction.SOUTH, iron);
		scene.idle(20);
		scene.addInstruction(new ArmSwingInstruction(arm, depotPose(arm, pickup), SWING_TICKS));
		scene.idle(SWING_TICKS);
		scene.world()
			.removeItemsFromBelt(pickup);
		scene.addInstruction(s -> withArm(s, arm, be -> be.heldItem = iron.copy()));
		scene.idle(10);
		say(scene, 90, 100, "It keeps looping through that one task, over and over", armFace, PonderPalette.WHITE, true);

		// —— 6. 空手右键臂：把它手里那件拿出来 ——
		// 真机语义（SequencedArmBlock:287-296 + giveToPlayer:313-322）：空手右键 = 臂手那件**进玩家手里**
		// （主手空就落主手，否则进背包，背包满才按原版掉在脚下）。思索里没有"玩家"，所以用一件
		// 掉落在臂前方的物品实体来演"它手里那件离开了爪子"，去处由下面这条文案说清楚。
		scene.overlay()
			.showControls(armFace, Pointing.RIGHT, 45)
			.rightClick(); // 不挂物品 = 空手
		scene.idle(7);
		scene.world()
			.createItemEntity(util.vector()
				.centerOf(arm)
				.add(0, 0.9, -0.6), new Vec3(0, 0.15, 0), iron.copy());
		scene.addInstruction(s -> withArm(s, arm, be -> be.heldItem = ItemStack.EMPTY));
		scene.idle(10);
		say(scene, 90, 100,
			"Empty-handed, a right-click takes what the arm holds (into your hand or bag); with something in hand it swaps the two",
			armFace, PonderPalette.GREEN, true);
	}

	/**
	 * 一条文案：<b>一次调用 = 一个 {@code text_N} 键</b>（{@link #TEXT_COUNT} 就是按这个数的调用次数）。
	 *
	 * @param show     显示多少 tick
	 * @param hold     显示完之后再等多少 tick（让观众看完）
	 * @param english  英文原文 —— 同时是语言键的兜底文案，必须与 {@code en_us.json} 里那条一字不差
	 */
	private static void say(CreateSceneBuilder scene, int show, int hold, String english, Vec3 point,
		PonderPalette color, boolean keyframe) {
		TextElementBuilder text = scene.overlay()
			.showText(show)
			.colored(color)
			.text(english)
			.pointAt(point)
			.placeNearTarget();
		if (keyframe)
			text.attachKeyFrame();
		scene.idle(hold);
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
