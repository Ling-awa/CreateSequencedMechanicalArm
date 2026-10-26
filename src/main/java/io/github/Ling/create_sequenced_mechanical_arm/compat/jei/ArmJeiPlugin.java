package io.github.Ling.create_sequenced_mechanical_arm.compat.jei;

import io.github.Ling.create_sequenced_mechanical_arm.Create_sequenced_mechanical_arm;
import io.github.Ling.create_sequenced_mechanical_arm.client.ArmProgramScreen;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.resources.ResourceLocation;

/**
 * JEI 联动（<b>可选</b>）：把 JEI 物品列表里的物品<b>拖到</b>操作表编辑器的幽灵槽上
 * （用户 2026-10-24："能否联动 JEI 呢，当存在 JEI 的时候，允许拖拽物品到虚拟槽位"）。
 *
 * <p><b>为什么这个类不需要任何"JEI 在不在"的判断</b>：JEI 自己扫描
 * {@code @JeiPlugin} 注解来发现插件 —— JEI 不在时这个类<b>永远不会被加载</b>
 * （没有人引用它，注解扫描也走不到），所以既不会 {@code NoClassDefFoundError}，
 * 也不需要 {@code ModList.get().isLoaded("jei")} 之类的开关。Create 自己的
 * {@code com.simibubi.create.compat.jei.CreateJEI} 就是同一个写法。
 *
 * <p>拖拽目标见 {@link ArmGhostIngredientHandler}：判据与"鼠标能点哪些幽灵槽"完全同一处
 * （{@code InactiveItemHandlerSlot.isActive()}），所以"编辑属性时一个槽都不激活"这条规则
 * 自动也管住了拖拽。
 */
@JeiPlugin
public class ArmJeiPlugin implements IModPlugin {

	private static final ResourceLocation UID =
		ResourceLocation.fromNamespaceAndPath(Create_sequenced_mechanical_arm.MODID, "jei");

	@Override
	public ResourceLocation getPluginUid() {
		return UID;
	}

	@Override
	public void registerGuiHandlers(IGuiHandlerRegistration registration) {
		// 只挂编辑器这一个界面：任务卡列表页没有幽灵槽，拖上去无处可落。
		registration.addGhostIngredientHandler(ArmProgramScreen.class, new ArmGhostIngredientHandler());
	}
}
