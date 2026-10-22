package io.github.Ling.create_sequenced_mechanical_arm.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;

import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.ArmCrankBoost;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

/**
 * 彩蛋「自给自足」的第二半：<b>把「这只曲柄正被臂摇着」这件事同步给客户端</b>。
 *
 * <p>为什么必须同步：容量在两端各算一次 —— 服务端算账（{@code notifyStressCapacityChange}），
 * 客户端算护目镜那一行"该装置提供的容量"（{@code GeneratingKineticBlockEntity:62-84}）。
 * 只改服务端，玩家戴护目镜看曲柄会读到 256、而网络实际是 512（{@code KineticNetwork} 的
 * currentCapacity 是同步值，那一栏是对的）—— 同一块屏幕两个数打架，等于自检撒谎。
 *
 * <p>走 {@code write/read} 而不是自己发一个包：{@code SmartBlockEntity.writeClient} 就是
 * {@code write(tag, registries, true)}，而曲柄在"开始摇 / 摇完"两个时刻都恰好会
 * {@code updateGeneratedRotation()} → {@code sendData()}（{@code HandCrankBlockEntity:47,96-99}），
 * 也就是说这个布尔会跟着曲柄本来就要发的同步包一起走，零额外流量、零额外时序。
 *
 * <p>两个方向都判 {@code inUse > 0}：写出去的值必须与 {@code HandCrankCapacityMixin} 的判据
 * 完全一致，否则"客户端显示 512 而服务端按 8 算"这种不一致就会从这条缝里钻进来。
 */
@Mixin(HandCrankBlockEntity.class)
public class HandCrankSyncMixin {

	@Inject(method = "write", at = @At("RETURN"))
	private void sequencedArm$writeBoost(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket,
		CallbackInfo ci) {
		if (!clientPacket)
			return;
		HandCrankBlockEntity self = (HandCrankBlockEntity) (Object) this;
		if (self.inUse > 0 && ArmCrankBoost.isBoosted(self.getLevel(), self.getBlockPos()))
			tag.putBoolean(ArmCrankBoost.SYNC_KEY, true);
	}

	@Inject(method = "read", at = @At("RETURN"))
	private void sequencedArm$readBoost(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket,
		CallbackInfo ci) {
		if (!clientPacket)
			return;
		HandCrankBlockEntity self = (HandCrankBlockEntity) (Object) this;
		if (tag.getBoolean(ArmCrankBoost.SYNC_KEY))
			ArmCrankBoost.mark(self.getLevel(), self.getBlockPos());
		else
			ArmCrankBoost.unmark(self.getLevel(), self.getBlockPos());
	}
}
