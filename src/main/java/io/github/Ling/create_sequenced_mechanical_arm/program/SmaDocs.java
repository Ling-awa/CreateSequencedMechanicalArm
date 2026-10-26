package io.github.Ling.create_sequenced_mechanical_arm.program;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

/**
 * {@code .sma} 编写手册的**落盘**：客户端启动时，如果 {@code sequenced_arm/docs/} 里少了哪一份，
 * 就从模组自带资源里复制一份出来（用户 2026-10-26：<i>"在启动游戏时如果没有检查到这两个文件就会自动添加"</i>）。
 *
 * <h2>为什么手册要落到游戏目录，而不是只在 Wiki 上</h2>
 * 手写脚本的玩家不是在浏览器前等着，他正对着 {@code sequenced_arm/scripts/} 那个文件夹 ——
 * 手册就摆在那里、可以被本地编辑器打开、可以随存档拷走、也可以被玩家自己加批注。
 * 这与 Create 把 {@code schematics/}（以及它的社区文档）放在游戏目录是同一种体感。
 *
 * <h2>三条纪律</h2>
 * <ol>
 *   <li><b>只补缺的，绝不覆盖</b>：玩家改过 / 翻译过的同名文件原样留着（
 *       {@link Files#exists} 判据只有这一处）；删掉它则下次启动恢复成出厂版本。</li>
 *   <li><b>失败只记日志，不抛</b>：写不出来（目录只读、磁盘满）不该让游戏起不来 ——
 *       手册是附加品，不是运行前置。</li>
 *   <li><b>文本只有一份来源</b>：正文就是仓库里的那两个 markdown 资源
 *       （{@code assets/<modid>/docs/sma_zh_cn.md} / {@code sma_en_us.md}），
 *       这里只负责搬运，**不要在 Java 里再写一遍**（写两遍必然漂移）。</li>
 * </ol>
 *
 * <p>⚠️ **只在客户端调**（{@code SequencedArmClient.clientSetup}）：脚本本身就属于玩家本机
 * （见 {@link ScriptFiles} 的类注释），专用的服务器上没有任何脚本文件，手册跟着没有意义。
 */
public final class SmaDocs {

	private static final Logger LOGGER = LogUtils.getLogger();

	/** 模组 jar 里那两个文档资源的根（{@code getResourceAsStream} 需要绝对路径）。 */
	private static final String RESOURCE_ROOT = "/assets/create_sequenced_mechanical_arm/docs/";

	/** 中文手册的文件名（与资源同名：目录里看到的名字就是资源名，方便"哪份是哪份"）。 */
	public static final String ZH_FILE = "sma_zh_cn.md";
	/** 英文手册的文件名。 */
	public static final String EN_FILE = "sma_en_us.md";

	/** 自检用的最小体量：一份真正的编写手册不可能这么短（挡"资源被替换成空文件 / 半截文件"）。 */
	private static final int MIN_BYTES = 2_000;

	private SmaDocs() {
	}

	/**
	 * 缺哪份补哪份（幂等）。开服/开局时调一次即可，重复调没有副作用。
	 *
	 * @return 这次**新写出去**的文件名（空表 = 两份都在，什么都没做）
	 */
	public static List<String> ensure() {
		List<String> written = new ArrayList<>();
		for (String name : List.of(ZH_FILE, EN_FILE)) {
			Path target = ScriptFiles.docsDirectory()
				.resolve(name);
			if (Files.exists(target))
				continue; // ★ 只补缺的：玩家改过的版本必须原样留着
			String body = readResource(name);
			if (body == null)
				continue; // 资源缺失的日志在 readResource 里已经打过
			try {
				Files.createDirectories(target.getParent());
				Files.writeString(target, body, StandardCharsets.UTF_8);
				written.add(name);
			} catch (IOException failed) {
				// 手册是附加品：写不出来不该让游戏起不来（纪律 ②）
				LOGGER.warn("写不出 .sma 手册 {}（{}）：这个功能只是少了一份离线文档，不影响运行", target, failed.toString());
			}
		}
		if (!written.isEmpty())
			LOGGER.info("[sma-docs] 已在 {} 补上编写手册：{}", ScriptFiles.DOCS_DIRECTORY, written);
		return written;
	}

	/**
	 * 自检：**资源在不在、能不能落盘**。
	 *
	 * <p>为什么要自动验：这两份文档坏了 / 忘了打进 jar，症状是"游戏照常启动、玩家文件夹里什么都没有"——
	 * 一句报错都不会有。所以这里既验资源（体积下限挡空文件），也真的把 {@link #ensure()} 跑一遍再验落盘结果。
	 * <p>反证：把资源改名 ⇒ 这条报"资源缺失"；把 {@code MIN_BYTES} 调到 1MB ⇒ 报"太短，可能不是完整手册"。
	 *
	 * @return {@code "OK（…）"} = 通过；否则是一句人话的失败原因
	 */
	public static String selfCheck() {
		List<String> problems = new ArrayList<>();
		for (String name : List.of(ZH_FILE, EN_FILE)) {
			String body = readResource(name);
			if (body == null)
				problems.add("资源缺失：" + RESOURCE_ROOT + name);
			else if (body.getBytes(StandardCharsets.UTF_8).length < MIN_BYTES)
				problems.add("资源太短（" + body.length() + " 字符）：" + name + " 可能不是完整手册");
		}
		List<String> written = ensure();
		for (String name : List.of(ZH_FILE, EN_FILE)) {
			Path target = ScriptFiles.docsDirectory()
				.resolve(name);
			if (!Files.isReadable(target))
				problems.add("落盘失败：" + target);
		}
		// ★ 「只补缺的、绝不覆盖」这条规则**真的验一遍**（用户要的是"没有就补"，不是"每次覆盖"）：
		//   往现有文件里塞一行标记 → 再跑一次 ensure() → 标记必须还在；验完把原文写回去。
		//   这条不能用"两次 ensure 后文件大小相同"代替：内容被覆盖成出厂版本时大小也相同。
		Path probe = ScriptFiles.docsDirectory()
			.resolve(EN_FILE);
		try {
			if (Files.isReadable(probe)) {
				String original = Files.readString(probe, StandardCharsets.UTF_8);
				String marked = original + "\n<!-- self-check marker -->\n";
				Files.writeString(probe, marked, StandardCharsets.UTF_8);
				ensure();
				boolean kept = Files.readString(probe, StandardCharsets.UTF_8)
					.contains("self-check marker");
				Files.writeString(probe, original, StandardCharsets.UTF_8);
				if (!kept)
					problems.add("ensure() 覆盖了已存在的文件 —— 玩家改过 / 翻译过的手册会被冲掉");
			}
		} catch (IOException failed) {
			problems.add("「不覆盖已有文件」自检读写失败：" + failed);
		}
		if (!problems.isEmpty())
			return String.join("；", problems);
		return "OK（中英两份编写手册都在 " + ScriptFiles.DOCS_DIRECTORY
			+ (written.isEmpty() ? "，本次无需补写" : "，本次补写了 " + written) + "；已存在的文件不会被覆盖）";
	}

	/** 从模组资源里读一份文本；读不到（或读崩）返回 {@code null} 并记一条 error。 */
	@Nullable
	private static String readResource(String name) {
		String path = RESOURCE_ROOT + name;
		try (InputStream in = SmaDocs.class.getResourceAsStream(path)) {
			if (in == null) {
				LOGGER.error("模组里找不到 .sma 手册资源 {} —— 打 jar 时漏了 assets/…/docs/", path);
				return null;
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException failed) {
			LOGGER.error("读 .sma 手册资源 {} 失败：{}", path, failed.toString());
			return null;
		}
	}
}
