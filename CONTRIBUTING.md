# 提交规范

本项目使用 [Conventional Commits](https://www.conventionalcommits.org/zh-hans/) 的子集：
**type / scope 用英文，描述用中文**。格式由 `.githooks/commit-msg` 强制校验。

## 格式

```
<type>(<scope>): <描述>
```

- `type`、`scope` 一律小写英文；`scope` 可省略。
- 冒号是**半角冒号 + 一个空格**。
- 描述用中文，写清楚做了什么，不要写“修改了一些东西”。
- 整行不超过 72 个字符，结尾不加句号。
- 破坏性变更：type 后加 `!`，并在正文写 `BREAKING CHANGE:` 说明。

## type 取值

| type | 用于 |
| --- | --- |
| `feat` | 新增功能 |
| `fix` | 修复缺陷 |
| `refactor` | 重构，不改变外部行为 |
| `perf` | 性能优化 |
| `docs` | 仅文档 / 注释 |
| `style` | 仅格式（空格、换行、import 排序），不改逻辑 |
| `test` | 测试相关 |
| `build` | 构建脚本 / 依赖 / Gradle 配置 |
| `ci` | CI 配置 |
| `chore` | 杂项：初始化、版本号、忽略文件等 |
| `revert` | 回滚某次提交 |

## scope 取值

取改动所在的层次，同一模块固定同一个词：

`home` 首页 · `search` 搜索 · `detail` 详情 · `player` 播放器 · `settings` 设置 · `auth` 授权/登录 · `data` 网络/仓库/缓存 · `model` 数据模型 · `ui` 通用组件 · `crash` 崩溃兜底 · `build` 构建 · `deps` 依赖

新增模块时先在此处登记，再使用。

## 示例

```
feat(player): 支持长按方向键连续快进
fix(home): 频道页抓取失败时回退到关键词搜索
refactor(data): 抽出腾讯接口的公共请求封装
perf(player): 弹幕渲染改为复用节点池
docs: 补充后端代理接口的配置说明
build(deps): 升级 Media3 到 1.4.1
chore: 初始化 ModaTv Android TV 项目骨架
```

反例，钩子会直接拒绝：

```
update               # 没有 type
fix:xxx              # 冒号后缺少空格
Fix(Player): xxx     # type / scope 必须小写
fix(player):修复      # 冒号后缺少空格
修复播放器 bug        # 没有 type
docs: 补充说明。      # 结尾不加句号
```

## 提交粒度

- 一次提交只做一件事：说得清、能单独回滚。
- 格式化与逻辑改动不要混在同一个提交里。
- 不相关模块不要塞进同一个提交。

## 发版说明（更新日志）

写在 `docs/release-notes/v<版本>.md`，会同时进 Release 正文和 App 的更新弹窗，是**给用户看的**，不是给维护者看的。

- 只写用户能感知到的变化；实现细节、函数名、文件名、内部机制一律不写。
- 简洁：一条一句话，能一句说清就别拆，能删就删，不堆背景和原理。
- 固定用编号列表，一项一行：`1、…`、`2、…`（中文顿号）；不要用 `-` / `*`，不要写成大段散文。
- 同类变化合并成一条，不逐条罗列技术点。
- 直接写编号条目，**不要再写「xxx 版本」这类版本号标题行**——版本号由 git tag / Release 标题体现，更新日志里只放内容；自更新等固定口径不必每次重复。
- 没有需要说明的也可以不写——App 会显示「这一版没有填写更新说明」，但不要拿提交标题凑数。

## 多行正文

需要说明动机或影响时，空一行后写正文，每行不超过 72 字符：

```
fix(player): 倍速切换后画面卡顿

ExoPlayer 在 setPlaybackSpeed 后会重置 surface，
改为在 STATE_READY 之后再应用倍速。
```

## 钩子

首次克隆仓库后执行一次：

```bash
git config core.hooksPath .githooks
```

之后 `git commit` 会校验提交信息，不合规直接拒绝。
`git commit --no-verify` 可跳过，仅限紧急情况。

同目录还有一个 `pre-commit` 内容扫描（提交前检查暂存区）：

- 拒绝 `local.properties`、`.idea/`、`*.jks` / `*.keystore` / `*.p12`、`.env`；
- 拒绝仍带值出现的旧热词键 `modatv.hotWordsAppId` / `hotWordsAppKey`：热词凭据已是代码常量
  （`data/Repo.kt`），示例文件现在只剩四个签名键，这两个键名留着只是为了拦旧分支 / 本地残留文件的回流；
- 拒绝疑似密钥字面量、32 位以上十六进制 / 40 位以上 base64 串；
- 拒绝公网 IP（loopback、通配、内网段与文档示例段放行）。

截图等二进制文件扫不到，**提交前自己看一眼图里有没有地址**。
