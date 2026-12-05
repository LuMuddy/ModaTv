# AGENTS.md

给在本仓库里写代码的人 / AI 编码代理看的**强制约定**。产品介绍看 [README.md](README.md)，
提交信息规范看 [CONTRIBUTING.md](CONTRIBUTING.md)。本章不描述功能，只描述「不许怎么做」。

---

## 分层与依赖方向

```
ui/*Screen.kt ──▶ TvViewModel ──▶ Repo ──▶ Api / CarouselSource / ChannelSource
                                   └─────▶ data/local/*Store  (DataStore)
```

- **屏幕层不碰 `Api`、不碰 `OkHttp`、不碰 DataStore**。要数据只调 `Repo` 的既有方法；
  `Repo` 是数据侧唯一门面，它的公开签名是跨模块契约——实现可以改，签名不要改。
- **异常在 ViewModel 内落成 UI 状态**（`Loading / Ready / Empty / Error`）。屏幕层拿不到 throw，
  所以任何新页面都不会因为网络失败白屏。不要为了「拿到原始异常」在屏幕层加 try/catch。
- **路由是手写的字符串对象**（`ui/Destinations.kt` 里的 `Dest`），不引 navigation-compose。
  新增页面 = 加一个 `Dest` 子类型 + 在 `AppRoot` 的 `when` 里加一个分支，
  不要偷偷引入路由库，也不要让两个页面共用一个路由靠参数 if-else 区分
  （`Dest.Completed` 与 `Dest.History` 分开就是这个原因：来源、删除粒度、点击行为都不同）。
- **`data/local` 里的 Store 只管读写，不含业务判断**。带阈值的判断要么是纯函数
  （如 `IntroOutroRules`），要么在 `Repo` / ViewModel 里，Store 里不出现「如果超过 95% 就……」。
- **`ui/player/PlayerEngine` 只认 Boolean / String / 原生类型**，不 import `data.local`
  的 `PlayerCore` / `DecoderMode`。内核层与设置层各自独立演进，映射留在上层做。

## 遥控器纪律

- 新增交互先在 D-Pad 上写清 **上 / 下 / 左 / 右 / 确认 / 返回** 六个语义，再动手画 UI。
- **焦点只有一个来源**。自绘 OSD 的焦点由 `OsdSlot` 单一索引维护；
  不要把 `PlayerView`、原生 `Button` 等自带焦点的控件塞进同一层，两套焦点必然互相抢键。
- **按键按「最上层接管」分层**：浮窗展开后它就是最上层，按键先归它，不穿透到底下的控制条。
  浮窗左右键按导航轴分派（横向档位条换值，纵向列表在左右键上静默），
  不要用「所有浮窗一律忽略左右键」糊过去——用户看到一排按钮却推不动。
- **返回键分层退出**：先关面板 → 再关 OSD → 再离开播放页 → 再退出应用。
  任何一层新增弹窗都要插进这条链，不能直接 finish。
- 首焦点靠「数据规模」触发的 `LaunchedEffect` + 多帧重试抢（见 `HomeScreen`），
  不要用布尔 key 的 `LaunchedEffect` —— key 一变协程就被取消，焦点会永久留在工具栏。

## 降级与兜底

- **附属功能失败不阻断主流程**：弹幕、封面、热词、演职员信息的失败一律静默降级
  （空列表 / 占位图 / 不显示），绝不阻断起播或首页。
- **首页只有 v.qq.com 一个数据源**，没有搜索兜底。抓不到就是这一屏空，由持久化缓存
  （`HomeCacheStore`）顶上。不要为了「让首页看起来有内容」把搜索结果塞进首页——
  这是有意的取舍：宁可空，也不拿别处的数据冒充。
- **档位失败进 TTL 黑名单**（10 分钟），不要改成立即永久隐藏：绝大多数失败是网络抖动，
  永久拉黑会让一个档位在整个进程生命周期内消失。
- **拉黑、缓存、重试都要带时间**。任何「永久」状态都要能回答：它什么时候恢复？

## 依赖与自造轮子

- **不加不必要的依赖**：图片加载用 OkHttp 手搓（`components/RemoteImage.kt`）、
  路由用字符串手写。引入新依赖前先回答「现有手写实现缺什么」。
- 依赖全部显式写在 `app/build.gradle.kts`，**不用 version catalog**。
- IJK 内核用 `xyz.doikki.android.dkplayer:player-ijk`（官方 0.8.8 只在已停服的 jcenter 上），
  native 库按 ABI 裁剪到 `arm64-v8a` + `armeabi-v7a`。加 ABI 前先算 APK 体积代价。
- 二维码矩阵用 `com.google.zxing:core` 在本地生成（只画矩阵，**不引 zxing-android-embedded**）：
  电视端不申请相机权限、也不自己扫码——扫码发生在手机微信那一侧，客户端只把内容编码成图。

## 存储约定

- 全部 DataStore Preferences，一个键缺失 = 「用户从未改过」，读不到时**静默退回默认值**，
  不要抛异常、不要写「首次运行迁移」逻辑。
- 一个存储域一个 DataStore 文件（`moda_history` / `moda_favorites` / `moda_completed` /
  `moda_home_cache` / `moda_intro_outro` / `moda_player_settings` / `moda_auth_session` /
  `moda_search_history` / `moda_copyright_notice`）。新增域 = 新增文件，
  不要往别人的文件里塞键。
- 枚举落盘用 `enum.name`，不存中文 label——改文案不能让旧数据失联。
- 「恢复默认」= 删键，不是写一个和默认值相同的值。

## 播放器与阈值

- 片头片尾的判定全部是 `IntroOutroRules` 里的**纯函数**（无 Context / DataStore / 协程），
  可以在 JVM 里直接验证边界。改阈值之前先读那里每条常量上的说明：
  1% 误触线、10% 上限线、60s 片头片尾最小间隔，每一条都对应一个真实故障；没有记录就不跳，不存在无记录兜底。
- 完成线是片长 95%（`COMPLETE_PERCENT`），**只有 `TvViewModel.markCompleted` 一个入口**。
  已看完的条目从历史移出、进 `moda_completed`，粒度是 `(cid, episodeIndex)` 不是 cid。

## 注释

- 注释写**为什么**，不写**是什么**。阈值、时序、按键分层这类「看代码看不出来理由」的地方必须有注释；
  `i++` 旁边不需要。
- 踩过的坑要留在注释里（例如「用布尔 key 的 LaunchedEffect 会导致焦点永久留在工具栏」）。

## 界面文案

- 所有会显示在屏幕上的文案**一律走 string 资源**（`res/values/strings_*.xml`，一个页面/模块一个文件、
  键名带前缀），代码里不许出现中文字面量。**只有日志与内部异常可以写中文**——它们不上屏，中文便于排错。
- **只有中文资源，没有 `values-en`**：界面语言固定为中文，不跟随系统语言。
  `values/` 就是默认资源，任何语言环境下都会取到它。不要为了「顺便支持英文」再加 `values-en`——
  那会让设置页在英文系统上独自变英文，与其它页面混排（这个坑踩过一次）。
- 错误文案只有一条路：数据层（`Repo` / `Api` / `PlayerEngine`）只抛 `AppError` / `PlayerError`，
  唯一翻译点是 `ui/components/ErrorText.kt`（`appErrorText` / `playerErrorText`）。
  不许在数据层拼中文，也不许在 UI 各处再写一份错误码映射。
- 枚举里要显示给用户的名字用 `@StringRes val xxxRes: Int`（如 `HomeTab.titleRes`），不存中文字符串。
- 带参数的文案用占位符（`%1$d` / `%1$s`），不要把数字拼进句子再上屏。

## 提交与验证

- 提交信息遵循 Conventional Commits，scope 见 CONTRIBUTING.md 的登记表：
  `<type>(<scope>): <中文描述>`，由 `.githooks/commit-msg` 强制校验
  （首次克隆执行 `git config core.hooksPath .githooks`）。
- 一次提交只做一件事；格式化与逻辑改动不混在同一个提交里。
- 发版说明（`docs/release-notes/v<版本>.md`）是给用户看的更新日志：只写用户能感知的变化，
  用 `1、…` / `2、…` 编号、一条一句话，开头不写「xxx 版本」标题行，别写实现细节
  （完整格式见 CONTRIBUTING.md「发版说明」）。
- 改动后至少跑通 `./gradlew assembleDebug`，再在真机 / 模拟器上手动走查涉及的那条遥控器路径。
  项目没有单元测试，手动走查就是功能验收的唯一手段——所以别只编译不点。
  CI（`.github/workflows/android-release.yml`）只做一件事：推 `v*` 标签时打签名 APK 发到 Release，
  它不跑任何测试，**CI 绿了不代表功能没问题**。签名密钥由 Secrets 注入成临时
  `local.properties`（热词凭据是代码常量，CI 不需要），规程见 [docs/RELEASE.md](docs/RELEASE.md)。
- **不要提交** `local.properties`、`.idea/`、`build/` 或任何真实 token / 授权码 / 指纹 / appKey。
  热词凭据是代码常量（`data/Repo.kt`）——那对 appID / appKey 是公共共享凭据，本来就随每个 APK
  发出去、抓包即可见，是上面「不许提交 appKey」的唯一例外，可以入库；签名密钥只放 `local.properties`；
  账号会话令牌是微信扫码换回来的运行时值（账号未激活时再补一次授权码激活），
  存应用自己的 `moda_auth_session`；指纹运行时算出——两者都不进任何文件。
  `.githooks/pre-commit` 会在提交前扫公网 IP、凭据键值与长密钥串，命中直接拒绝——
  被它拦下时先确认是真泄露还是误报，不要习惯性地 `--no-verify`。
- **截图属于代码**：仓库是公开的，图里的二维码、账号会话令牌、搜索词一样会泄露。
  授权码已不是常驻凭据，二维码却是——谁拿着截图里的 `uuid` 去扫都能确认登录，等同一份口令。
  截图前逐项确认，三项都要有明确结论，不许「大概没有」：① 授权门只拍还没被扫的初始态
  （扫过就重开一屏再拍），② 授权码输入框里有字就清空、没字也要看清它确实是空的，
  ③ 设置页 / 播放页不出现任何会话令牌。任何一项拿不准就打码，提交前再复查一次。
