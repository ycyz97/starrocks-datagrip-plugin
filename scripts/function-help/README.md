# 中英文函数说明生成工具

本目录维护中英文函数说明的生成方式；生成的 HTML 继续提交到 `src/main/functionHelp/`。Gradle 普通构建直接打包 HTML，无须安装 Node.js 依赖或联网下载文档。

## 安装与生成

需要 Node.js 22.13 或更高版本。在仓库根目录运行以下命令（PowerShell 中可将 `npm` 写为 `npm.cmd`）：

```text
npm --prefix scripts/function-help ci --ignore-scripts
npm --prefix scripts/function-help run generate
npm --prefix scripts/function-help test
npm --prefix scripts/function-help run check -- --offline
```

`package-lock.json` 锁定依赖及其完整性校验值，无须设置 `NODE_PATH`，也不依赖 curl 或机器上的 Codex 运行时。

首次生成按 `sources.json` 中的固定提交下载源文档，统一换行和行尾空白后校验 SHA-256，缓存到 `build/function-help/<revision>/`。之后可传入 `--offline` 完全离线生成或检查。缓存不进入 Git；干净检出需要先联网生成一次。

可用参数：

- `--check`：只比较输出，发现缺失、过期页面时以非零状态退出，不修改 HTML。
- `--offline`：只使用已经校验的缓存；缺少源文件时明确失败。
- `--language=en` 或 `--language=zh`：只更新指定语言的 HTML。
- `--update-lock`：从固定提交重新下载源文档并更新其 SHA-256 锁定值。用于有意升级源版本，不与 `--offline`、`--check` 混用。

## 来源与人工修正

`sources.json` 显式记录每个函数的中英文来源、共享文档的章节选择器、人工覆盖文件和必要的英文示例引用。生成工具不从现有输出 HTML 猜测来源，也不读取浮动的 `main` 分支。

每个函数生成独立标题、语法和示例。窗口函数通过章节选择器提取单个函数；别名使用自己的调用名称。合并文档中不能安全分离的内容，使用独立覆盖稿。缺少选择器、章节或自身调用语法时生成失败。

`overrides/en/` 保存已有英文人工拆分和修正，包括窗口函数、列大小函数、ADDDATE、DATE_ADD 和 SCHEMA。HTML 覆盖稿保留已有内容，不再从官方整篇文档覆盖回来；新增稿件可使用 Markdown。`overrides/zh/` 保存中文补充和独立说明。修改这些源文件后重新生成，避免直接修改生成的 HTML。

没有独立官方页面的条目会明确说明这一限制，并从插件 `functions.xml` 展示函数签名。历史 HTML 中仍存在但已不在当前函数目录中的条目，保留映射中的旧签名，不推测业务语义。

## 升级官方文档

1. 将 `sources.json` 的 `revision` 改为经过确认的 StarRocks 完整提交 SHA。
2. 对新增函数和路径变化显式更新 `functions` 映射，检查人工覆盖稿是否需要同步更新。
3. 运行 `npm --prefix scripts/function-help run generate -- --update-lock`。
4. 审阅来源锁定值和 HTML 差异，运行工具测试、离线一致性检查及 Gradle `validateStarRocksFunctionHelp`。
5. 将来源映射、必要的覆盖稿、锁文件和生成的 HTML 一起提交。

源文件下载或校验失败、映射缺失、覆盖稿不存在、章节选择失败时，工具在写入任何 HTML 前停止。未映射的旧 HTML 也会报错，需明确处理，避免无声遗留。
