package io.github.Ling.create_sequenced_mechanical_arm.client.ponder;

import io.github.Ling.create_sequenced_mechanical_arm.Create_sequenced_mechanical_arm;
import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmRegistration;

import net.createmod.ponder.api.registration.StoryBoardEntry;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.registration.PonderLocalization;
import net.createmod.ponder.foundation.registration.PonderSceneRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 思索场景的自检：**注册、脚本、文案、结构** 四件事各查一次，一次说清楚。
 *
 * <p>为什么值得写：这四件里的每一件坏掉都是**安静**的 ——
 * 没注册 ⇒ 悬停物品时根本没有思索键；脚本抛异常 ⇒ 打开场景才炸；
 * 文案键缺一个 ⇒ 界面上出现一串原始 key（我们刚在编辑器那边被这个坑咬过）；
 * {@code .nbt} 缺失 ⇒ 加载处只打一行日志，场景空空如也却"看起来正常"。
 *
 * <p>怎么查文案：走 **datagen 那条路**。{@code PonderLocalization.provideLang} 生成语言文件时就是
 * {@code PonderSceneRegistry.compileScene(this, entry, null)}（{@code PonderLocalization:152-156}）——
 * world 传 null，脚本只排指令、不碰世界。所以这一条能在标题界面第一 tick 就跑，
 * 而 {@code I18n.get} 对缺键会原样返回键名，正好拿来判"缺"。
 */
public final class ArmPonderSelfCheck {

	/** ponder 开"编辑模式"时缺键的返回值（{@code PonderLocalization:106}）。 */
	private static final String MISSING_SPECIFIC = "MISSING_SPECIFIC";

	private ArmPonderSelfCheck() {}

	public static String selfCheck(Minecraft mc) {
		List<String> problems = new ArrayList<>();
		List<String> notes = new ArrayList<>();

		ResourceLocation item = SequencedArmRegistration.SEQUENCED_ARM_ITEM.getId();
		if (!PonderIndex.getSceneAccess()
			.doScenesExistForId(item))
			problems.add("动力臂物品上没挂场景（插件没注册上？）");

		// 逐个场景查：注册 / 脚本能编译 / 文案键齐 + 条数不漂 / 结构 nbt 在位。
		// 清单来自 ArmPonderScenes.SCENES（注册与自检读同一张表），不会出现"注册了三个、只查了一个"。
		int schematicMissing = 0;
		for (ArmPonderScenes.SceneEntry expected : ArmPonderScenes.SCENES) {
			StoryBoardEntry entry = findEntry(item, expected.id());
			if (entry == null) {
				problems.add("注册表里找不到 " + expected.id());
				continue;
			}
			checkScene(expected, entry, problems, notes);

			// 结构文件：位置由 PonderSceneRegistry:128-138 写死为 assets/<ns>/ponder/<path>.nbt
			ResourceLocation schematic = ResourceLocation.fromNamespaceAndPath(
				Create_sequenced_mechanical_arm.MODID, "ponder/" + expected.id() + ".nbt");
			// 缺结构**不算红**：那份 .nbt 是要在游戏里框选导出的作者资产，没放之前场景只是空的。
			// 但必须写进这条日志，否则"空场景"和"场景坏了"在界面上长得一模一样。
			if (!hasResource(mc, schematic)) {
				schematicMissing++;
				notes.add(expected.id() + " 的结构待补（" + schematic + "）");
			}
		}
		if (schematicMissing == 0)
			notes.add("结构 nbt 都在位");

		if (!problems.isEmpty())
			return String.join("；", problems) + "；" + String.join("，", notes);
		return "OK（" + ArmPonderScenes.SCENES.size() + " 个场景已挂到动力臂，" + String.join("，", notes) + "）";
	}

	private static StoryBoardEntry findEntry(ResourceLocation item, String sceneId) {
		for (Map.Entry<ResourceLocation, StoryBoardEntry> registered : PonderIndex.getSceneAccess()
			.getRegisteredEntries()) {
			StoryBoardEntry entry = registered.getValue();
			// 同一件物品挂着多个场景，所以按**结构路径**（= 场景 id）区分，不能只看 component
			if (entry.getComponent()
				.equals(item)
				&& entry.getSchematicLocation()
					.getPath()
					.equals(sceneId))
				return entry;
		}
		return null;
	}

	/** 编译一遍场景（world = null），逐条核对文案键，并盯住"文案条数漂移"。 */
	private static void checkScene(ArmPonderScenes.SceneEntry expected, StoryBoardEntry entry, List<String> problems,
		List<String> notes) {
		String prefix = Create_sequenced_mechanical_arm.MODID + ".ponder." + expected.id() + ".";
		PonderScene scene;
		try {
			scene = PonderSceneRegistry.compileScene(new PonderLocalization(), entry, null);
		} catch (Throwable t) {
			// 不往上抛：一条坏的场景不该把后面几条自检一起吞掉
			problems.add(expected.id() + " 脚本编译抛异常（" + t + "）");
			return;
		}

		if (isMissing(scene.getString("header"), prefix + "header"))
			problems.add(expected.id() + " 标题文案缺失 " + prefix + "header");

		int present = 0;
		for (int i = 1; i <= expected.textCount(); i++) {
			String key = "text_" + i;
			if (isMissing(scene.getString(key), prefix + key))
				problems.add("文案缺失 " + prefix + key);
			else
				present++;
		}
		String nextKey = "text_" + (expected.textCount() + 1);
		if (!isMissing(scene.getString(nextKey), prefix + nextKey))
			problems.add(expected.id() + " 的文案比登记的 " + expected.textCount() + " 多（" + nextKey
				+ " 已被占用），把 SCENES 里的条数加一");

		notes.add(expected.id() + " 文案 " + present + "/" + expected.textCount() + " 齐");
	}

	/** 缺键的判据：I18n 把键原样吐回来，或编辑模式下吐 MISSING_SPECIFIC。 */
	private static boolean isMissing(String resolved, String expectedKey) {
		return resolved == null || resolved.isEmpty() || resolved.equals(expectedKey) || resolved.equals(MISSING_SPECIFIC);
	}

	private static boolean hasResource(Minecraft mc, ResourceLocation location) {
		// getResource 不抛受检异常（真正可能抛的是拿到 Resource 之后的 open()），这里只需要"在不在"
		return mc.getResourceManager()
			.getResource(location)
			.isPresent();
	}
}
