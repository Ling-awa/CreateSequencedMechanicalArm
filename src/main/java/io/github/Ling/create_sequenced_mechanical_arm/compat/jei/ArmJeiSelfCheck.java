package io.github.Ling.create_sequenced_mechanical_arm.compat.jei;

import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.ModFileScanData;

/**
 * 自检：<b>JEI 到底能不能"看见"我们的插件</b>（{@link ArmJeiPlugin}）。
 *
 * <p>为什么这条能自动验：JEI（NeoForge 版）发现插件的唯一来源是
 * <b>NeoForge 自己的注解扫描数据</b> —— {@code mezz.jei.neoforge.startup.ForgePluginFinder}
 * 遍历 {@code ModList.get().getAllScanData()}、把带 {@code @JeiPlugin} 注解的类名反射实例化。
 * 所以"我们那个类在不在扫描数据里"就是"JEI 能不能发现它"的<b>充要条件</b>，
 * 不需要进世界、也不需要 JEI 在场就能断言（注解与类都编在我们自己的 mod 里）。
 *
 * <p>⚠️ <b>这个类一个 JEI 类型都不能引用</b>（连 {@code ArmJeiPlugin.class} 都不行）：
 * JEI 没装时那个类加载即抛 {@code NoClassDefFoundError}，而本自检必须能在**不装 JEI**
 * 的客户端上照跑。所以下面两处都用字符串（类名 / 注解描述符）。
 * 代价是"改了类名忘了改这里"——那条正好会被本自检抓红（它比对的就是那个字面量）。
 */
public final class ArmJeiSelfCheck {

	private ArmJeiSelfCheck() {
	}

	/** {@code ArmJeiPlugin} 的类名。改类名时这里必须跟着改，否则本自检变红。 */
	private static final String PLUGIN_CLASS =
		"io.github.Ling.create_sequenced_mechanical_arm.compat.jei.ArmJeiPlugin";

	/** JEI 的插件注解（ASM 描述符形式，避免引用 JEI 的类）。 */
	private static final String JEI_PLUGIN_ANNOTATION = "Lmezz/jei/api/JeiPlugin;";

	/** @return {@code "OK（…）"} = 通过；否则是一句人话的失败原因 */
	public static String selfCheck() {
		try {
			for (ModFileScanData scanData : ModList.get()
				.getAllScanData())
				for (ModFileScanData.AnnotationData annotation : scanData.getAnnotations()) {
					if (!JEI_PLUGIN_ANNOTATION.equals(annotation.annotationType()
						.getDescriptor()))
						continue;
					if (PLUGIN_CLASS.equals(annotation.memberName()))
						return "OK（NeoForge 的注解扫描里有 @JeiPlugin 的 " + PLUGIN_CLASS
							+ "，JEI 进世界时会实例化它并把拖拽挂到编辑器上）";
				}
			return "注解扫描里没有 @JeiPlugin 的 " + PLUGIN_CLASS
				+ " —— JEI 就永远发现不了我们的插件（拖拽功能不会出现）。"
				+ "检查：类是否在 main 源集里、注解是否拼错、类名是否改了却没同步这里";
		} catch (Throwable t) {
			return "查询 NeoForge 注解扫描数据抛异常：" + t;
		}
	}
}
