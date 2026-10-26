package io.github.Ling.create_sequenced_mechanical_arm.sequencedarm;

import io.github.Ling.create_sequenced_mechanical_arm.Create_sequenced_mechanical_arm;
import io.github.Ling.create_sequenced_mechanical_arm.client.ArmProgramScreen;
import io.github.Ling.create_sequenced_mechanical_arm.client.ClipboardChecklistOverlay;
import io.github.Ling.create_sequenced_mechanical_arm.client.ItemTooltips;
import io.github.Ling.create_sequenced_mechanical_arm.client.OperationSelectionOverlay;
import io.github.Ling.create_sequenced_mechanical_arm.client.ProgramImportScreen;
import io.github.Ling.create_sequenced_mechanical_arm.client.ponder.ArmPonderPlugin;
import io.github.Ling.create_sequenced_mechanical_arm.program.SmaDocs;

import net.createmod.ponder.foundation.PonderIndex;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** 客户端注册（方块实体渲染器 + 菜单界面 + HUD 图层）。 */
@EventBusSubscriber(modid = Create_sequenced_mechanical_arm.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class SequencedArmClient {

	/**
	 * 注册思索场景（把 {@code arm_transfer} 挂到动力臂物品上）。
	 *
	 * <p>为什么在这个时机：ponder 在 {@code PonderClient.modLoadCompleted()} 里才把所有插件跑一遍
	 * （{@code PonderIndex.registerAll()}），而 {@code FMLClientSetupEvent} 比它早。Create 自己也是
	 * 在同一时机注册的（{@code CreateClient:112}），跟着它就不会踩到"插件来晚了"的坑。
	 */
	@SubscribeEvent
	public static void clientSetup(FMLClientSetupEvent event) {
		event.enqueueWork(() -> PonderIndex.addPlugin(new ArmPonderPlugin()));
		// 物品描述（Create 那套"按住 Shift 查看描述"）：把我们自己的物品挂进 Create 的
		// TooltipModifier 注册表。正文全在语言文件里（键 = descriptionId + ".tooltip.*"），
		// 为什么是"注册修饰器"而不是自己写 tooltip 事件，见 client/ItemTooltips 的类注释。
		event.enqueueWork(ItemTooltips::register);
		// .sma 编写手册：缺哪份补哪份（只补不覆盖，写不出来只记日志）。
		// 为什么在客户端：脚本本身就属于玩家本机（见 program/ScriptFiles 的类注释），
		// 专用服务器上没有脚本文件，手册跟着没有意义。
		event.enqueueWork(SmaDocs::ensure);
	}

	@SubscribeEvent
	public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
		event.registerBlockEntityRenderer(SequencedArmRegistration.SEQUENCED_ARM_BE.get(), SequencedArmRenderer::new);
	}

	@SubscribeEvent
	public static void registerScreens(RegisterMenuScreensEvent event) {
		event.register(SequencedArmRegistration.ARM_PROGRAM_MENU.get(), ArmProgramScreen::new);
		// 操作导入桌：界面与贴图复用蓝图桌那套（用户口径）；列表来自**玩家本机**的
		// sequenced_arm/scripts/（客户端自己扫，服务端不碰文件），内容则由客户端分片上传
		event.register(SequencedArmRegistration.PROGRAM_IMPORT_MENU.get(), ProgramImportScreen::new);
	}

	/**
	 * 「当前操作」选择条（复刻 Create 部署蓝图那条 HUD）+「副手剪贴板清单」。
	 *
	 * <p>{@code registerAboveAll} 而不是塞进 {@code RenderGuiEvent.Post}：这样它就是标准的 HUD 图层，
	 * 跟着原版 GUI 一起被 {@code F1}（{@code options.hideGui}）与其它图层的可见性规则管，
	 * 也是 Create 自己注册 {@code SchematicHandler} 的同一条路。
	 */
	@SubscribeEvent
	public static void registerGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAboveAll(
			ResourceLocation.fromNamespaceAndPath(Create_sequenced_mechanical_arm.MODID, "operation_selection"),
			OperationSelectionOverlay.INSTANCE);
		// 清单画在选择条**之后**（后注册的画在上面）：两者分别在屏幕左边与底部中间，
		// 正常不会重叠；真重叠时清单更靠边、也让清单在上，免得被选择条压掉一行。
		event.registerAboveAll(
			ResourceLocation.fromNamespaceAndPath(Create_sequenced_mechanical_arm.MODID, "clipboard_checklist"),
			ClipboardChecklistOverlay.INSTANCE);
	}

}
