package io.github.Ling.create_sequenced_mechanical_arm.client.ponder;

import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmAngleTarget;
import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmBlockEntity;

import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.instruction.TickingInstruction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 让思索里的臂**真的**走出那一段：逐 tick 把姿态算出来、直接写进方块实体。
 *
 * <p>为什么必须自己写这一条：思索里的方块实体**从不 tick**（{@code PonderLevel.tick()} 只推进
 * 粒子和实体，见 ponder 1.0.82 {@code PonderLevel:208-230}；整个库没有一处 {@code tickBlockEntities}）。
 * 真机里姿态是 {@code SequencedArmBlockEntity.tickMovementProgress} 每 tick 推一点推出来的，
 * 在场景里没人推它 ⇒ 不写这条指令，臂就是一根焊死的铁棍。
 *
 * <p>为什么不是"另做一套动画"：这里用的是**真机那个纯函数** {@code poseAt(progress, from, aimed, ..)}
 * （{@code SequencedArmBlockEntity.java:1385}）—— 「前半段折回静止位、后半段伸向目标」的顺序、
 * 旋转的整段因子、爪子的角度全都在里面。所以思索里看到的走位和进游戏后的走位是同一套数值，
 * 不会出现"教程里很顺、真机里乱摆"这种两套动画的经典坑。
 *
 * <p>写法照抄 Create 自己的 {@code AnimateBlockEntityInstruction}（它用来驱动轴承/绳轮/机械手）：
 * 非阻塞 + 每 tick 改值 + 最后一 tick 再写一次把末态钉死。
 */
public class ArmSwingInstruction extends TickingInstruction {

	private final BlockPos armPos;
	/** 这一次要摆到的姿态。 */
	private final SequencedArmAngleTarget aimed;
	/** 起点姿态：第一 tick 从方块实体上**实拍**，不按相位猜（真机也是这么修的，见 angleTarget 注释）。 */
	private SequencedArmAngleTarget from;

	public ArmSwingInstruction(BlockPos armPos, SequencedArmAngleTarget aimed, int ticks) {
		super(false, ticks);
		this.armPos = armPos;
		this.aimed = aimed;
	}

	@Override
	protected void firstTick(PonderScene scene) {
		SequencedArmBlockEntity arm = arm(scene);
		if (arm == null)
			return;
		from = SequencedArmAngleTarget.of(arm.baseAngle.getValue(), arm.lowerArmAngle.getValue(),
			arm.upperArmAngle.getValue(), arm.headAngle.getValue());
	}

	@Override
	public void tick(PonderScene scene) {
		super.tick(scene); // 内部把 remainingTicks 减一，所以进度要在这之后算
		SequencedArmBlockEntity arm = arm(scene);
		if (arm == null || from == null)
			return;
		float progress = 1 - remainingTicks / (float) totalTicks;
		SequencedArmAngleTarget pose = SequencedArmBlockEntity.poseAt(progress, from, aimed, from.baseAngle);
		apply(arm, pose);
		if (remainingTicks == 0)
			apply(arm, pose); // 末态写两遍：让插值彻底停在目标上，不留半帧偏移
	}

	/** 把一份姿态灌进臂。{@code setValueNoUpdate} 而不是 {@code setValue}：这里没有"上一帧"，不需要追赶。 */
	public static void apply(SequencedArmBlockEntity arm, SequencedArmAngleTarget pose) {
		arm.baseAngle.setValueNoUpdate(pose.baseAngle);
		arm.lowerArmAngle.setValueNoUpdate(pose.lowerArmAngle);
		arm.upperArmAngle.setValueNoUpdate(pose.upperArmAngle);
		arm.headAngle.setValueNoUpdate(pose.headAngle);
	}

	private SequencedArmBlockEntity arm(PonderScene scene) {
		BlockEntity be = scene.getWorld()
			.getBlockEntity(armPos);
		return be instanceof SequencedArmBlockEntity arm ? arm : null;
	}
}
