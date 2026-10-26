package io.github.Ling.create_sequenced_mechanical_arm.compat.jei;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import io.github.Ling.create_sequenced_mechanical_arm.client.ArmProgramScreen;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/**
 * 让 JEI 的物品列表能<b>拖到</b>操作表编辑器的幽灵槽上（图标 / 幽灵过滤器物品 / 频率物品）。
 *
 * <p>写法照 Create 自己的 {@code com.simibubi.create.compat.jei.GhostIngredientHandler}
 * （它对时刻表 / 过滤设置等界面用的就是这个）：
 * <ul>
 *   <li><b>哪些槽能拖</b>：只列 <b>激活</b>的幽灵槽 —— 与"鼠标点得进去哪些槽"是<b>同一个判据</b>
 *       （{@code InactiveItemHandlerSlot.isActive()}，见 {@link ArmProgramScreen#ghostSlotAccepts}）。
 *       编辑属性时一个槽都不激活 ⇒ 那时 JEI 拖不进来任何东西，和鼠标点击的行为一致。</li>
 *   <li><b>落在哪</b>：{@link ArmProgramScreen#ghostSlotArea} 直接取菜单里那个 {@code Slot} 的
 *       坐标（= 画出来的物品位置），<b>绝对屏幕坐标</b>（Create 那份也是加 {@code getGuiLeft()}）。</li>
 *   <li><b>拖完做什么</b>：{@link ArmProgramScreen#setGhostSlot} —— 与用鼠标把物品放进那个槽
 *       完全同一条路：客户端那份 {@code ghostInventory} 当帧更新 + {@code GhostItemSubmitPacket}
 *       同步给服务端。条目模型仍然只在关编辑器时读一次幽灵槽，所以这里<b>不碰</b>程序对象。</li>
 * </ul>
 *
 * <p>物品一律按<b>1 个</b>落进槽里（与 Create 那份一致）：幽灵槽表达的是"哪种物品"，
 * 不是"多少个"。
 */
public class ArmGhostIngredientHandler implements IGhostIngredientHandler<ArmProgramScreen> {

	@Override
	public <I> List<Target<I>> getTargetsTyped(ArmProgramScreen gui, ITypedIngredient<I> ingredient, boolean doStart) {
		List<Target<I>> targets = new ArrayList<>();
		// 幽灵槽里只谈物品：频率是物品对、过滤器是物品、图标也是物品。
		// 别的类型（流体之类）落到这里就没有目标，JEI 因而不会显示任何可放的位置。
		if (ingredient.getType() != VanillaTypes.ITEM_STACK)
			return targets;
		int slots = gui.ghostSlotCount();
		for (int slot = 0; slot < slots; slot++)
			if (gui.ghostSlotAccepts(slot))
				targets.add(new GhostTarget<>(gui, slot));
		return targets;
	}

	@Override
	public void onComplete() {
		// 松手之后不需要收尾：落槽那一刻已经写进幽灵槽并同步过去了（见 setGhostSlot）。
	}

	/**
	 * 让 JEI 给可落的那几个槽画高亮框 —— 否则玩家不知道"能拖到哪"。
	 * Create 那份也是返回 {@code true}（它留了个"以后自己画得更好看"的 TODO，我们照现状即可）。
	 */
	@Override
	public boolean shouldHighlightTargets() {
		return true;
	}

	/** 一个可落的幽灵槽：矩形 + "把这一件放进去"。 */
	private record GhostTarget<I>(ArmProgramScreen gui, int slot) implements Target<I> {

		@Override
		public Rect2i getArea() {
			return gui.ghostSlotArea(slot);
		}

		@Override
		public void accept(@Nullable I ingredient) {
			if (ingredient instanceof ItemStack stack)
				gui.setGhostSlot(slot, stack);
		}
	}
}
