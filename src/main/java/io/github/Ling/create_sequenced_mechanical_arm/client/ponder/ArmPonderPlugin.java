package io.github.Ling.create_sequenced_mechanical_arm.client.ponder;

import io.github.Ling.create_sequenced_mechanical_arm.Create_sequenced_mechanical_arm;
import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmRegistration;

import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

/**
 * 把我们的思索场景挂到「可编程动力臂」这个物品上。
 *
 * <p>为什么挂在**物品**上：Ponder 的索引键就是物品注册名
 * （{@code PonderTooltipHandler:125} 用 {@code getKeyOrThrow(stack.getItem())} 去查场景），
 * 所以玩家把鼠标放在臂上、按住思索键（默认 W）就能看到它。
 *
 * <p>为什么是客户端的东西：整个 ponder 库只在客户端存在（它 {@code import} 了 {@code Minecraft}），
 * 注册点必须跟着 Create 走 —— 它也是在客户端 setup 里注册自己的插件
 * （Create 6.0.10 {@code CreateClient:112}）。
 */
public class ArmPonderPlugin implements PonderPlugin {

	@Override
	public String getModId() {
		return Create_sequenced_mechanical_arm.MODID;
	}

	@Override
	public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
		// "arm_basic" / "arm_example" 会被解析成 <modid>:<id>，再去找
		// assets/<modid>/ponder/<id>.nbt（ponder PonderSceneRegistry:128-138）
		ResourceLocation item = SequencedArmRegistration.SEQUENCED_ARM_ITEM.getId();
		for (ArmPonderScenes.SceneEntry entry : ArmPonderScenes.SCENES)
			helper.forComponents(item)
				.addStoryBoard(entry.id(), entry.board());
	}
}
