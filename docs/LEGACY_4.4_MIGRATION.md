# ModaTv Android 4.4（API 19）移植方案

> 分支：`feature/android4.4-legacy`。目标：让老电视盒子（Android 4.4 / KitKat，常见 armv7）
> 也能安装使用。本文记录**为什么这么做**和**怎么分阶段落地**，实现细节看代码注释。

## 一、为什么必须换掉 Compose

master 的 UI 全部是 Jetpack Compose，当前解析到 **Compose 1.10.0**（BOM `2025.12.01`），
它的 `ui` / `foundation` 清单里 `minSdkVersion="23"`。因此 master 连 Android 5.x 都装不上，
4.4（API 19）更无可能。`androidx.tv:tv-material`、`activity-compose`、`lifecycle 2.8` 也都要求 21+。

结论：要上 4.4，UI 层必须整体改成 **View/XML**，这不是改个 `minSdk` 能解决的。

## 二、复用边界（这决定了工作量）

| 层 | 文件 | 4.4 分支处理 |
|---|---|---|
| 数据层 | `data/`、`data/local/`（Repo/Api/Parser/各 Store/IntroOutroRules…） | **原样复用**，仅 OkHttp 4→3.12、DataStore 1.1→1.0 |
| 模型 | `model/` | 原样复用 |
| ViewModel | `ui/TvViewModel.kt`（2100 行业务逻辑） | **复用**，仅把 Compose 状态原语换成 `legacy/state` 垫片 |
| 播放内核 | `ui/player/PlayerEngine.kt` | 改为 **IJK-only**（移除 media3/ExoPlayer，4.4 不可靠） |
| 崩溃页 | `ui/CrashActivity.kt` | 复用（本来就是 View） |
| 路由 | `ui/Destinations.kt` | 复用（纯字符串对象） |
| **UI 屏幕** | 原 29 个 Compose 文件 | **全部重写为 View/XML** |

关键技巧：`TvViewModel` 只用了 Compose 的 4 个状态原语（`mutableStateOf` /
`mutableStateListOf` / `mutableStateMapOf` + `getValue/setValue` 委托）。这 4 个本质是普通
Kotlin 运算符，不依赖 Compose 运行时。`legacy/state/LegacyState.kt` 提供同名同签名的
可观察替代实现（写状态时通知 `LegacyStateBus`），把 import 一换，2100 行 ViewModel 零改动复用。

## 三、依赖矩阵（minSdk 19 可用版本）

| 依赖 | master | 4.4 分支 | 原因 |
|---|---|---|---|
| Compose | BOM 2025.12.01 | **移除** | min 23 |
| androidx.tv:tv-material | 1.0.0 | **移除** | 依赖 Compose |
| activity-compose | 1.9.3 | **移除** | min 21 + Compose |
| appcompat | — | **1.6.1** | min 14，提供 AppCompatActivity/主题 |
| recyclerview | — | **1.3.2** | min 19 |
| constraintlayout | — | **2.1.4** | min 14 |
| core-ktx | 1.13.1 | **1.12.0** | min 19 |
| lifecycle | 2.8.7 | **2.6.2** | min 14 |
| okhttp | 4.12.0 | **3.12.13** | 3.12 是最后支持 API 19 的分支 |
| datastore | 1.1.7 | **1.0.0** | min 14 |
| media3 | 1.4.1 | **移除** | 4.4 不可靠，改用 IJK |
| IJK (dkplayer) | 3.3.7 | **3.3.7** | 保留，armv7/arm64 so 都在 |

ABI：`arm64-v8a` + `armeabi-v7a`（老盒子基本是 armv7，新机 arm64）。

## 四、4.4 上除 minSdk 之外的真实坑

1. **TLS**：4.4 的 `SSLSocket` 默认不启用 TLS 1.2，部分 HTTPS 会握手失败。OkHttp 3.12
   会在支持时启用；若后端只给 TLS 1.3 则无解——需后端保留 TLS 1.2。
2. **内存/性能**：老盒子常 512MB~1GB、弱 CPU。这也是不用 Compose 的理由之一；IJK 走软解更稳。
3. **主题**：`Theme.Material` 是 API 21+，已换成 `Theme.AppCompat.NoActionBar`。
4. **媒体/播放**：media3 需要 API 21+，已改 IJK-only（软解打包在 so 里，老盒子兼容性最好）。

## 五、分阶段落地

- [x] **P0 地基**：分支 + minSdk 19 + 依赖降级 + `legacy/state` 垫片 + IJK-only + 删 Compose UI。
      目标产物：`assembleDebug` 在 minSdk 19 下编译通过，起屏能拉到首页数据（第一块纵向切片）。
- [x] **P1 首页**（MVP）：Tab 横向栏 + 卡片墙（RecyclerView + 手搓图片加载）+ 焦点/首焦点 + 刷新。
- [x] **P2 授权门**：扫码/授权码（QrCode 用 zxing 本地生成，View 版）+ 1.5s 轮询。
- [x] **P3 详情**（MVP）：简介 + 选集网格 + 收藏/续播落点 + D-Pad。
- [x] **P4 播放**（MVP）：SurfaceView + IJK + 进度/播放暂停/快退快进；OSD 面板（选集/档位/倍速）待补。
- [x] **P5 列表页**：历史 / 已看完 / 收藏（共用一个 LibraryScreen）+ 清空。
- [x] **P6 设置**（MVP）：播放信息 + 数据清理 + 关于（三子页合并为一屏）。
- [~] **P7 收尾**：TV 模拟器(API33/arm64)已实测——授权门/首页/详情/播放(本地流真出画、进度、暂停前进)、
      返回分层、历史落盘、已看完(95% 判定)、设置、搜索(真实热词) 全通；**剩 API19 真盒子 + 真实后端播放**未验。

## 六、Android 4.4 兼容性静态校验（已完成）

- `./gradlew :app:lintDebug`：**0 errors**（NewApi 全部清零）。
- 修复的会在 4.4 直接崩的 Java8/API24 调用：
  - `ConcurrentHashMap.newKeySet()` → `Collections.newSetFromMap(ConcurrentHashMap)`（字段初始化即会解析，4.4 上 NoSuchMethodError）
  - `ConcurrentHashMap.computeIfAbsent()` → `getOrPut`（ConcurrentMap 走 putIfAbsent）
  - `KeySetView.clear()` → 随上一条一并消除
- 已知仍需真机确认的运行时项：4.4 的 TLS1.2（后端需保留 TLS1.2）、弱机软解性能。

> 说明：P1 之后每一屏都从 `git show master:app/src/main/java/...` 取原 Compose 实现的逻辑，
> 按 AGENTS.md 的遥控器纪律（六键语义、单一焦点源、返回分层）重写为 View。
