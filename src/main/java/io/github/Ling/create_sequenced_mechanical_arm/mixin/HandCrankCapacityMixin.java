package io.github.Ling.create_sequenced_mechanical_arm.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;

import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.ArmCrankBoost;

/**
 * 彩蛋「自给自足」的第一半：<b>被我们的臂摇着的手摇曲柄，容量基数按 16 算</b>（512 SU @32rpm）。
 *
 * <h2>为什么注入在这里、而不是 {@code HandCrankBlockEntity}</h2>
 * 容量是从 {@link KineticBlockEntity#calculateAddedStressCapacity()}（{@code KineticBlockEntity:185-189}）
 * 取 {@code BlockStressValues.getCapacity(方块)} 的，曲柄<b>没有</b>覆写它 —— 所以目标类必须是
 * 声明它的 {@code KineticBlockEntity}（Mixin 只认目标类自己声明的方法，继承来的方法按名字注入会直接失败）。
 * 再用 {@code instanceof HandCrankBlockEntity} 收窄，别的方法实体一律原样返回。
 *
 * <h2>为什么判据里要 {@code inUse > 0}</h2>
 * {@link ArmCrankBoost} 的标记按"窗口"过期，但窗口是按 tick 算的：臂每 10 tick 内摇一次就一直新鲜。
 * 而曲柄真正的状态只有一个 —— {@code inUse}（每次被摇置 10，每 tick 减一，归零即停）。
 * 两个条件同时成立才是"此刻正被臂摇着"，任一不成立就退回原版的 8（256 SU）。
 *
 * <h2>什么时候会被调用（决定了标记的时序必须早于它）</h2>
 * {@code GeneratingKineticBlockEntity.updateGeneratedRotation()} 里两处：
 * {@code notifyStressCapacityChange(calculateAddedStressCapacity())} 与
 * {@code applyNewSpeed(prev, 0)} → 归零那一趟。而 {@code HandCrankBlockEntity.turn()} 是
 * <b>先</b>置 {@code inUse = 10}、<b>再</b>调 {@code updateGeneratedRotation()} —— 所以我们只要在
 * 调用方块 {@code use} <b>之前</b>打标记（{@code RightClickBridge} 里那一行），这里就一定读得到。
 */
@Mixin(KineticBlockEntity.class)
public class HandCrankCapacityMixin {

	@Inject(method = "calculateAddedStressCapacity", at = @At("RETURN"), cancellable = true)
	private void sequencedArm$armCrankedCapacity(CallbackInfoReturnable<Float> cir) {
		if (!((Object) this instanceof HandCrankBlockEntity crank))
			return;
		if (crank.inUse <= 0)
			return; // 没在转：曲柄根本没出力，别给它加成
		if (!ArmCrankBoost.isBoosted(crank.getLevel(), crank.getBlockPos()))
			return; // 这一下不是我们的臂摇的（玩家手摇 / 已过窗口）
		cir.setReturnValue(ArmCrankBoost.ARM_CAPACITY_BASE);
	}
}
