package io.github.Ling.create_sequenced_mechanical_arm.client.ponder;

import com.simibubi.create.foundation.ponder.CreateSceneBuilder;

import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmAngleTarget;
import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmBlockEntity;
import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmRegistration;

import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.TextElementBuilder;
import net.createmod.ponder.api.scene.PonderStoryBoard;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.createmod.ponder.foundation.PonderScene;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.List;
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

	/** 场景一 id：「基本用法」。**同时**是 {@code assets/<modid>/ponder/<id>.nbt} 的文件名和文案键的中段。 */
	public static final String BASIC_ID = "arm_basic";
	/** 场景二 id：「生产精密构件示例」。同样三处一致（nbt 文件名 / 注册名 / title 的第一参数）。 */
	public static final String EXAMPLE_ID = "arm_example";

	/**
	 * 一个场景的三件套：id、文案条数、脚本。
	 *
	 * <p><b>为什么把"文案条数"放在这里</b>：文案键的编号是 {@code showText().text()} 的调用顺序自增
	 * （ponder {@code PonderScene:404-417}），多一条少一条都不报错、只会安静错位。本类的写法保证
	 * 「一次 {@link #say} = 一个键」，所以这个数就是该场景里 {@code say(...)} 的调用次数；
	 * 注册与自检都从这张表读，不会出现"注册了三个、自检只查到一个"。
	 */
	public record SceneEntry(String id, int textCount, PonderStoryBoard board) {}

	/** 场景清单（注册顺序 = 思索界面里的顺序）。 */
	public static final List<SceneEntry> SCENES = List.of(
		new SceneEntry(BASIC_ID, 18, ArmPonderScenes::basic),
		new SceneEntry(EXAMPLE_ID, 11, ArmPonderScenes::example));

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

	// ——— 场景二「生产精密构件」的摆法（来自 run/schematics/arm_example.nbt，已用 NbtTool 解析确认）———
	/** 臂：(2,1,2)。 */
	public static final BlockPos EX_ARM = new BlockPos(2, 1, 2);
	/** 64 金板：(1,1,0)。 */
	public static final BlockPos EX_GOLD = new BlockPos(1, 1, 0);
	/** 64 小齿轮：(0,1,1)。 */
	public static final BlockPos EX_COG = new BlockPos(0, 1, 1);
	/** 64 大齿轮：(0,1,2)。 */
	public static final BlockPos EX_LARGE_COG = new BlockPos(0, 1, 2);
	/** 64 铁粒：(0,1,3)。 */
	public static final BlockPos EX_NUGGET = new BlockPos(0, 1, 3);
	/** 加工位：(2,1,0)。 */
	public static final BlockPos EX_ASSEMBLY = new BlockPos(2, 1, 0);
	/** 漏斗：(3,2,0)，朝西插进桶里。 */
	public static final BlockPos EX_FUNNEL = new BlockPos(3, 2, 0);
	/** 接产物的桶：(4,2,0)。 */
	public static final BlockPos EX_BARREL = new BlockPos(4, 2, 0);
	/** 动力：竖直轴小齿轮 (2,1,3) + 朝下的创造马达 (2,2,3)（这份 nbt 里由 NbtTool 补进去的）。 */
	public static final BlockPos EX_COG_WHEEL = new BlockPos(2, 1, 3);
	public static final BlockPos EX_MOTOR = new BlockPos(2, 2, 3);

	/** 一次摆动花几 tick。真机是 {@code 1024 / |转速|}（32 转/分 ⇒ 32 tick），这里取同一个数。 */
	private static final int SWING_TICKS = 32;

	/** 场景二节奏更紧，摆得短一点（同样的动作，只是演得快）。 */
	private static final int EX_SWING = 18;

	private ArmPonderScenes() {}

	public static void basic(SceneBuilder builder, SceneBuildingUtil util) {
		CreateSceneBuilder scene = new CreateSceneBuilder(builder);
		scene.title(BASIC_ID, "The basics of a programmable mechanical arm");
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

		// —— 1. 臂 + 齿轮 + 马达**一次**入场（用户口径：不要"臂先单独进一次"；
		//      不展开应力，只讲动力是经齿轮传进来的）——
		Selection power = util.select()
			.position(cog)
			.add(util.select()
				.position(motor));
		// 转向：**啮合的两只齿轮必须反向**（用户 2026-10-24 实测纠错：原来整组写同一个符号，
		// 画面上臂底座那只齿轮与紧贴它的小齿轮同向转，那是错的）。
		// 依据 Create 源码 {@code RotationPropagator:107-117}：两个小齿轮正交互相邻、同一条转轴 ⇒ 速度修正 -1；
		// 而同轴相接（顶上的马达 ↔ 它下面那格齿轮）修正为 +1 ⇒ 同向。
		// ⚠️ setKineticSpeed 对**整个选区**写同一个 Speed（{@code CreateSceneBuilder:228-236}），
		// 所以必须分两次调，不能指望它自己按啮合关系算符号。
		scene.world()
			.setKineticSpeed(power, RPM); // 马达 + 小齿轮：同轴 ⇒ 同向
		scene.world()
			.setKineticSpeed(armSel, -RPM); // 臂与小齿轮啮合 ⇒ 反向
		scene.world()
			.showSection(power.add(armSel), Direction.DOWN);
		scene.idle(10);
		say(scene, 80, 90, "Like the mechanical arm, rotation comes in through the cogwheel",
			util.vector()
				.topOf(cog),
			PonderPalette.WHITE, true);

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
	 * 场景二：「生产精密构件示例」。
	 *
	 * <p>要讲的是**怎么设计生产**：先中键定原点、建两个任务、把「取出 / 放入 / 调用」录进去、导入臂，
	 * 然后看它一轮一轮地干，直到料尽。
	 *
	 * <p><b>为什么"新建任务 / 插一条调用"只能靠文案</b>：思索没法打开编辑器界面（那是真 GUI），
	 * 所以这两步用文本框说，其余每一步都配一个"对着哪一格右键"的操作框 + 目标高亮。
	 *
	 * <p><b>配方</b>（Create 的灌注/序列组装）：金板为底，小齿轮 → 大齿轮 → 铁粒 为一轮，共 5 轮，
	 * 产出 1 个精密构件。中间产物在游戏里是 {@code create:incomplete_precision_mechanism}，
	 * 这里只在第一次装件时演示它一次，之后不再重画（同一件物品在 NBT 里继续演化）。
	 */
	public static void example(SceneBuilder builder, SceneBuildingUtil util) {
		CreateSceneBuilder scene = new CreateSceneBuilder(builder);
		scene.title(EXAMPLE_ID, "Example: producing precision mechanisms");
		scene.configureBasePlate(0, 0, PLATE_SIZE);
		scene.showBasePlate();
		scene.idle(20);

		ItemStack card = SequencedArmRegistration.OPERATION_TABLE.get()
			.getDefaultInstance();
		ItemStack gold = createItem("create:golden_sheet");
		ItemStack cog = createItem("create:cogwheel");
		ItemStack largeCog = createItem("create:large_cogwheel");
		ItemStack nugget = createItem("minecraft:iron_nugget");
		ItemStack incomplete = createItem("create:incomplete_precision_mechanism");
		ItemStack product = createItem("create:precision_mechanism");

		BlockPos arm = EX_ARM;
		BlockPos goldDepot = EX_GOLD;
		BlockPos cogDepot = EX_COG;
		BlockPos largeDepot = EX_LARGE_COG;
		BlockPos nuggetDepot = EX_NUGGET;
		BlockPos assembly = EX_ASSEMBLY;
		BlockPos funnel = EX_FUNNEL;
		BlockPos barrel = EX_BARREL;

		Vec3 armFace = util.vector()
			.blockSurface(arm, Direction.WEST);
		Vec3 goldFace = util.vector()
			.blockSurface(goldDepot, Direction.NORTH);
		Vec3 cogFace = util.vector()
			.blockSurface(cogDepot, Direction.NORTH);
		Vec3 largeFace = util.vector()
			.blockSurface(largeDepot, Direction.NORTH);
		Vec3 nuggetFace = util.vector()
			.blockSurface(nuggetDepot, Direction.NORTH);
		Vec3 assemblyFace = util.vector()
			.blockSurface(assembly, Direction.NORTH);
		Vec3 funnelFace = util.vector()
			.blockSurface(funnel, Direction.NORTH);
		Selection armSel = util.select()
			.position(arm);

		// 0) 工作单元登场：三个料台 + 金板台 + 加工位 + 臂 + 动力，然后漏斗与桶
		Selection power = util.select()
			.position(EX_COG_WHEEL)
			.add(util.select()
				.position(EX_MOTOR));
		// 转向照第一节的规矩：马达与小齿轮同轴（同向）、臂与齿轮啮合（反向）
		scene.world()
			.setKineticSpeed(power, RPM);
		scene.world()
			.setKineticSpeed(armSel, -RPM);
		scene.world()
			.showSection(util.select()
				.fromTo(cogDepot, nuggetDepot)
				.add(util.select()
					.position(goldDepot))
				.add(util.select()
					.position(assembly))
				.add(armSel)
				.add(power), Direction.DOWN);
		scene.world()
			.showSection(util.select()
				.position(funnel), Direction.WEST);
		scene.idle(5);
		scene.world()
			.showSection(util.select()
				.position(barrel), Direction.WEST);
		scene.idle(10);
		say(scene, 80, 90, "This one turns gold sheets into precision mechanisms", armFace, PonderPalette.WHITE, true);

		// 1) 原点（与第一节同一条规矩）
		scene.overlay()
			.showControls(armFace, Pointing.RIGHT, 45)
			.showing(PonderGestures.middleClick())
			.withItem(card);
		scene.idle(7);
		scene.overlay()
			.showOutline(PonderPalette.INPUT, new Object(), armSel, 80);
		say(scene, 80, 90, "Same rule as before: middle-click the arm first, to put the origin on it", armFace,
			PonderPalette.INPUT, true);

		// 2) 两个任务（编辑器界面在思索里打不开，只能用文字说）
		scene.overlay()
			.showControls(armFace, Pointing.RIGHT, 45)
			.rightClick()
			.whileSneaking()
			.withItem(card);
		say(scene, 85, 95, "Sneak and right-click into edit mode, and make two tasks: main loop, and assemble",
			armFace, PonderPalette.WHITE, true);

		// 3) 任务一第 1 条：取出金板
		scene.overlay()
			.showOutline(PonderPalette.OUTPUT, new Object(), util.select()
				.position(goldDepot), 70);
		scene.overlay()
			.showControls(goldFace, Pointing.RIGHT, 40)
			.rightClick()
			.withItem(card);
		say(scene, 80, 90, "Entry 1 of the main loop: take a gold sheet", goldFace, PonderPalette.OUTPUT, true);

		// 4) 任务一第 2 条：放入加工位
		scene.overlay()
			.showOutline(PonderPalette.OUTPUT, new Object(), util.select()
				.position(assembly), 70);
		scene.overlay()
			.showControls(assemblyFace, Pointing.RIGHT, 40)
			.rightClick()
			.withItem(card);
		say(scene, 80, 90, "Entry 2: put it down on the assembly depot", assemblyFace, PonderPalette.OUTPUT, true);

		// 5) 插一条「调用」：任务二 ×5
		say(scene, 90, 100, "Insert a call right after entry 2: target task assemble, times 5", assemblyFace,
			PonderPalette.GREEN, true);

		// 6) 任务一第 3、4 条：取出成品 -> 放进漏斗
		scene.overlay()
			.showControls(assemblyFace, Pointing.RIGHT, 40)
			.rightClick()
			.withItem(card);
		say(scene, 80, 90, "Entry 3: take the finished piece back off the assembly depot", assemblyFace,
			PonderPalette.OUTPUT, true);
		scene.overlay()
			.showOutline(PonderPalette.OUTPUT, new Object(), util.select()
				.position(funnel), 70);
		scene.overlay()
			.showControls(funnelFace, Pointing.RIGHT, 40)
			.rightClick()
			.withItem(card);
		say(scene, 85, 95, "Entry 4: drop it into the funnel - the funnel feeds the barrel", funnelFace,
			PonderPalette.OUTPUT, true);

		// 7) 任务二：三对「取出 + 组装」
		scene.overlay()
			.showOutline(PonderPalette.OUTPUT, new Object(), util.select()
				.fromTo(cogDepot, nuggetDepot), 90);
		say(scene, 90, 100, "Switch to task assemble: a cogwheel, a large cogwheel and an iron nugget, each taken and deployed",
			cogFace, PonderPalette.WHITE, true);
		say(scene, 90, 100, "Deploy means pressing the held part onto whatever sits on the assembly depot - that is the recipe",
			assemblyFace, PonderPalette.GREEN, false);

		// 8) 导入
		scene.overlay()
			.showControls(armFace, Pointing.RIGHT, 50)
			.rightClick()
			.withItem(card);
		scene.idle(7);
		scene.overlay()
			.showOutline(PonderPalette.GREEN, new Object(), armSel, 70);
		say(scene, 80, 90, "Six entries done, so import it: right-click the arm with the table", armFace,
			PonderPalette.GREEN, true);

		// 到这里"该怎么设计"就讲完了（用户口径：判定思索结束，玩家可以关掉、也可以点下一个）。
		// markAsFinished 只做一件事：让界面上的「下一个」提前闪一下；后面的动画照样继续播。
		scene.markAsFinished();

		// —— 之后**不再加任何文案**（用户口径：结束以后不必再描述），只让臂干活 ——

		// 料一次性给够：四只料台各放一整组（64）
		scene.world()
			.createItemOnBeltLike(goldDepot, Direction.SOUTH, createStack("create:golden_sheet", 64));
		scene.world()
			.createItemOnBeltLike(cogDepot, Direction.SOUTH, createStack("create:cogwheel", 64));
		scene.world()
			.createItemOnBeltLike(largeDepot, Direction.SOUTH, createStack("create:large_cogwheel", 64));
		scene.world()
			.createItemOnBeltLike(nuggetDepot, Direction.SOUTH, createStack("minecraft:iron_nugget", 64));
		scene.idle(20);

		// 金板 -> 加工位
		pickUp(scene, arm, goldDepot, gold, createStack("create:golden_sheet", 63));
		putDown(scene, arm, assembly, gold);
		// 一轮三件
		pickUp(scene, arm, cogDepot, cog, createStack("create:cogwheel", 63));
		deploy(scene, arm, assembly, incomplete);
		pickUp(scene, arm, largeDepot, largeCog, createStack("create:large_cogwheel", 63));
		deploy(scene, arm, assembly, ItemStack.EMPTY);
		pickUp(scene, arm, nuggetDepot, nugget, createStack("minecraft:iron_nugget", 63));
		deploy(scene, arm, assembly, ItemStack.EMPTY);
		// 5 轮之后就是成品
		scene.world()
			.removeItemsFromBelt(assembly);
		scene.world()
			.createItemOnBeltLike(assembly, Direction.UP, product);
		scene.idle(10);
		// 取出成品 -> 漏斗
		pickUp(scene, arm, assembly, product);
		putDown(scene, arm, funnel, product);
		// 接着做下一件（演到这里结束，臂一直在工作）
		pickUp(scene, arm, goldDepot, gold, createStack("create:golden_sheet", 62));
		putDown(scene, arm, assembly, gold);
		pickUp(scene, arm, cogDepot, cog, createStack("create:cogwheel", 62));
		deploy(scene, arm, assembly, incomplete);
		pickUp(scene, arm, largeDepot, largeCog, createStack("create:large_cogwheel", 62));
		deploy(scene, arm, assembly, ItemStack.EMPTY);
	}

	/** 走到料台、把那件取走（并挂到爪子上）。 */
	private static void pickUp(CreateSceneBuilder scene, BlockPos arm, BlockPos from, ItemStack stack) {
		pickUp(scene, arm, from, stack, ItemStack.EMPTY);
	}

	/**
	 * 同上，但取走之后把剩下的那堆**放回料台**。
	 *
	 * <p>为什么需要它：{@code removeItemsFromBelt} 是把整摞拿走（置物台只放一摞），
	 * 而场景二里料台上一开始就摆着 64 个 —— 取走一个之后那摞还剩 63 个，
	 * 不补回去就会变成"拿一次整摞消失"，和"给够一组"的画面自相矛盾。
	 */
	private static void pickUp(CreateSceneBuilder scene, BlockPos arm, BlockPos from, ItemStack stack,
		ItemStack remaining) {
		scene.addInstruction(new ArmSwingInstruction(arm, depotPose(arm, from), EX_SWING));
		scene.idle(EX_SWING);
		scene.world()
			.removeItemsFromBelt(from);
		if (!remaining.isEmpty())
			scene.world()
				.createItemOnBeltLike(from, Direction.UP, remaining);
		scene.addInstruction(s -> withArm(s, arm, be -> be.heldItem = stack.copy()));
	}

	/** 走到目标、放下手上那件（{@code display} 为空 = 只清爪子，不在目标上生成东西）。 */
	private static void putDown(CreateSceneBuilder scene, BlockPos arm, BlockPos to, ItemStack display) {
		scene.addInstruction(new ArmSwingInstruction(arm, depotPose(arm, to), EX_SWING));
		scene.idle(EX_SWING);
		if (!display.isEmpty())
			scene.world()
				.createItemOnBeltLike(to, Direction.UP, display);
		scene.addInstruction(s -> withArm(s, arm, be -> be.heldItem = ItemStack.EMPTY));
	}

	/** 「组装」：手上那件压到加工位上（{@code display} 非空时把加工位那件换成它）。 */
	private static void deploy(CreateSceneBuilder scene, BlockPos arm, BlockPos assembly, ItemStack display) {
		scene.addInstruction(new ArmSwingInstruction(arm, depotPose(arm, assembly), EX_SWING));
		scene.idle(EX_SWING);
		scene.addInstruction(s -> withArm(s, arm, be -> be.heldItem = ItemStack.EMPTY));
		if (!display.isEmpty()) {
			scene.world()
				.removeItemsFromBelt(assembly);
			scene.world()
				.createItemOnBeltLike(assembly, Direction.UP, display);
		}
	}

	/** 按 id 取一件物品（{@code create:xxx} 或 {@code minecraft:xxx}）；取不到就是空气，思索里不会因此崩。 */
	private static ItemStack createItem(String id) {
		ResourceLocation key = ResourceLocation.parse(id);
		return new ItemStack(BuiltInRegistries.ITEM.get(key));
	}

	/** 按 id 取一组（{@code count} 个）—— 场景二"料一次性给够"用的就是它。 */
	private static ItemStack createStack(String id, int count) {
		ResourceLocation key = ResourceLocation.parse(id);
		return new ItemStack(BuiltInRegistries.ITEM.get(key), Math.min(count, 64));
	}

	/**
	 * 一条文案：<b>一次调用 = 一个 {@code text_N} 键</b>（{@link SceneEntry#textCount} 就是按这个数的调用次数）。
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
