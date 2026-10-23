package io.github.Ling.create_sequenced_mechanical_arm.client.ponder;

import net.createmod.catnip.gui.element.ScreenElement;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索操作框（{@code showControls}）里能用的手势图标。
 *
 * <p>为什么需要它：Ponder 只带左键 / 右键 / 滚轮三种现成图标
 * （{@code PonderGuiTextures.ICON_LMB / ICON_RMB / ICON_SCROLL}），**没有中键**，
 * 而我们的操作表恰恰用「中键」设原点。{@code InputElementBuilder.showing(ScreenElement)}
 * 收任意 {@code ScreenElement}（ponder {@code InputWindowElement:71-75}），
 * 所以这里用矩形拼一个 16×16 的「鼠标 + 按下中键」图标 —— 不引贴图，免得为一个像素图多带一份资源。
 *
 * <p>尺寸约定：图标位是 24×24（{@code InputWindowElement:112-115/139-145}），
 * 且渲染时整体放大 1.5 倍 ⇒ 这里按 <b>16×16</b> 画，正好铺满。
 */
public final class PonderGestures {

	private PonderGestures() {}

	/** 中键（按下滚轮）图标。 */
	public static ScreenElement middleClick() {
		return (graphics, x, y) -> {
			int white = 0xFFFFFFFF;
			outline(graphics, x, y, white);
			// 中键：竖条画实，与左右两半之间留一道缝
			graphics.fill(x + 6, y + 2, x + 10, y + 3, white);
			graphics.fill(x + 7, y + 3, x + 9, y + 9, white);
		};
	}

	/** 鼠标外框（上圆下方，矩形拼到"能认出来"就够）。 */
	private static void outline(GuiGraphics graphics, int x, int y, int color) {
		graphics.fill(x + 3, y + 1, x + 13, y + 3, color);   // 上沿
		graphics.fill(x + 3, y + 1, x + 5, y + 14, color);   // 左侧
		graphics.fill(x + 11, y + 1, x + 13, y + 14, color); // 右侧
		graphics.fill(x + 4, y + 13, x + 12, y + 15, color); // 下沿
	}
}
