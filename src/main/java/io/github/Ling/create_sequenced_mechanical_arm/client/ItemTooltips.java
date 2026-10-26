package io.github.Ling.create_sequenced_mechanical_arm.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.simibubi.create.foundation.item.ItemDescription;
import com.simibubi.create.foundation.item.TooltipModifier;

import io.github.Ling.create_sequenced_mechanical_arm.sequencedarm.SequencedArmRegistration;

import net.createmod.catnip.lang.FontHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;

/**
 * 物品的<b>机械动力风格描述</b>（悬停时先看到一行「按住 Shift 查看描述」，按住 Shift 才展开正文）。
 * 用户 2026-10-26：「为物品添加机械动力的描述功能」。
 *
 * <h2>为什么只是"注册一个修饰器"，而不是自己写 tooltip 事件</h2>
 * Create 的整套物品描述（折行、{@code _下划线_} 金色高亮、条件/行为两栏排版、按住 Shift / Ctrl 的
 * 标题行）都已经在 {@link ItemDescription} + {@code TooltipHelper} 里了。它的分发口是
 * {@code TooltipModifier.REGISTRY}（{@code com.simibubi.create.foundation.item.TooltipModifier}）：
 * Create 自己的每个物品都是在注册时挂一个 {@link ItemDescription.Modifier} 进去
 * （{@code Create.java:93-95} 用 {@code setTooltipModifierFactory} 就是这么干的），
 * 而 {@code ClientEvents.addToItemTooltip} 对**所有**物品都查这张表 —— 所以外部模组只要往同一张表里
 * 登记自己的物品，就自动获得同一套渲染，一个字都不用重写。
 *
 * <h2>正文写在哪</h2>
 * 全在语言文件里，键是 {@code <物品的 descriptionId>.tooltip.summary} / {@code .conditionN} /
 * {@code .behaviourN}（见 {@code ItemDescription.fillBuilder}）：
 * <ul>
 *   <li>{@code summary} —— 灰白色的总述，一句；</li>
 *   <li>{@code conditionN} —— 深灰色的触发条件（「潜行右键时：」）；</li>
 *   <li>{@code behaviourN} —— 该条件下的行为，缩进一行。</li>
 * </ul>
 * {@code _文字_} 之间的部分会被画成**高亮色**（{@code TooltipHelper.cutTextComponent} 按 {@code _}
 * 交替取样式，所以下划线必须成对）。
 *
 * <p>⚠️ <b>{@code condition} 的编号必须从 1 开始连续</b>：{@code fillBuilder} 读到第一个不存在的
 * {@code conditionN} 就 <b>break</b>，中间空一号会让后面所有条目**静默消失**（界面上只是少了几行）。
 * 这条由 {@link #selfCheck} 盯着。
 *
 * <p>⚠️ 只在客户端注册（{@code SequencedArmClient.clientSetup} 里调）：{@link ItemDescription} 引用
 * {@code net.minecraft.client.*}，在专用服务器上是**不存在的类**。
 */
public final class ItemTooltips {

	private ItemTooltips() {
	}

	/** 有描述的物品（三条，与语言文件里的键一一对应）。 */
	private static List<Item> described() {
		return List.of(SequencedArmRegistration.OPERATION_TABLE.get(),
			SequencedArmRegistration.OPERATION_RECORD.get(),
			SequencedArmRegistration.PROGRAM_IMPORT_TABLE_ITEM.get());
	}

	/** 挂上描述（客户端 setup 时调一次；重复注册会抛 {@code IllegalArgumentException}）。 */
	public static void register() {
		for (Item item : described())
			TooltipModifier.REGISTRY.register(item,
				new ItemDescription.Modifier(item, FontHelper.Palette.STANDARD_CREATE));
	}

	/**
	 * 自检：三件物品的描述键在<b>两份语言文件里都齐</b>，且 {@code condition/behaviour} 的编号
	 * <b>从 1 开始连续、没有空洞、也没有越界残留</b>。
	 *
	 * <p>为什么值得自动验：缺键时 Create 什么都不画（物品就是"没有描述"），界面上看不出是"没写"还是
	 * "写错了地方"；而编号空洞更是**静默截断** —— 后面所有条件与行为一起消失，只剩前几条。
	 * <p>反证：把 zh 里的 {@code .condition2} 删掉（或把 {@code .condition3} 的名字抄错）⇒ 这条立刻红，
	 * 并把具体键名打进日志。
	 *
	 * @return {@code "OK（…）"} = 通过；否则是一句人话的失败原因（含具体键名）
	 */
	public static String selfCheck(Minecraft mc) {
		Map<String, String> zh = ArmProgramScreen.readLang(mc, "zh_cn");
		Map<String, String> en = ArmProgramScreen.readLang(mc, "en_us");
		if (zh.isEmpty() || en.isEmpty())
			return "读不到语言文件（zh=" + zh.size() + " en=" + en.size() + "）";
		List<String> problems = new ArrayList<>();
		int groups = 0;
		for (Item item : described()) {
			String base = item.getDescriptionId() + ".tooltip";
			String summary = base + ".summary";
			if (!zh.containsKey(summary))
				problems.add("zh 缺 " + summary);
			if (!en.containsKey(summary))
				problems.add("en 缺 " + summary);
			// 收集两份文件里出现过的 conditionN 编号，要求恰好是 1..n（连续、无空洞、无越界残留）
			Set<Integer> numbers = new TreeSet<>();
			numbers.addAll(conditionNumbers(zh, base));
			numbers.addAll(conditionNumbers(en, base));
			int n = 0;
			for (int number : numbers) {
				n++;
				if (number != n) {
					problems.add(base + " 的条件编号不连续（缺第 " + n + " 组，实际有 " + numbers + "）");
					break;
				}
			}
			groups += n;
			for (int i = 1; i <= n; i++) {
				for (String kind : new String[] { "condition", "behaviour" }) {
					String key = base + "." + kind + i;
					if (!zh.containsKey(key))
						problems.add("zh 缺 " + key);
					if (!en.containsKey(key))
						problems.add("en 缺 " + key);
				}
				// 高亮标记成对：TooltipHelper 按 `_` 交替取样式，落单的 `_` 会让整段颜色错到行尾
				String behaviour = zh.get(base + ".behaviour" + i);
				if (behaviour != null && behaviour.chars()
					.filter(c -> c == '_')
					.count() % 2 != 0)
					problems.add("zh " + base + ".behaviour" + i + " 里的 _ 高亮标记没有成对");
			}
		}
		if (!problems.isEmpty())
			return String.join("；", problems);
		return "OK（" + described().size() + " 件物品的描述键两边都齐，条件共 " + groups + " 组）";
	}

	/** 这一组键里出现过的 {@code conditionN} 编号（{@code N} 不是数字的忽略）。 */
	private static List<Integer> conditionNumbers(Map<String, String> lang, String base) {
		List<Integer> out = new ArrayList<>();
		String prefix = base + ".condition";
		for (String key : lang.keySet()) {
			if (!key.startsWith(prefix))
				continue;
			try {
				out.add(Integer.parseInt(key.substring(prefix.length())));
			} catch (NumberFormatException notANumber) {
				out.addAll(Arrays.asList(-1)); // 让"编号不是数字"也进集合 ⇒ 上面那条连续性断言变红
			}
		}
		return out;
	}
}
