# ModaTv 4.4（API 19）分支交付说明

分支：`feature/android4.4-legacy`。目标：让老电视盒子（Android 4.4 / KitKat，常见 armv7）也能安装使用。

## 一、这个分支做了什么

- **UI 全部从 Jetpack Compose 改为 View/XML**（Compose 1.10 的 ui/foundation 要求 minSdk 23，4.4 不可能用）。
- **复用业务层**：`data/`、`model/`、`ui/player/PlayerEngine`、`ui/TvViewModel`（2100 行）原样保留。
  ViewModel 只把 Compose 的 4 个状态原语换成 `legacy/state/LegacyState.kt` 的无依赖垫片，逻辑零改动。
- 依赖降级到 4.4 可用版本：OkHttp 4.12→3.12.13、DataStore 1.1.7→1.0.0、media3 移除（改 IJK-only）、
  appcompat/recyclerview 补位。详见 [LEGACY_4.4_MIGRATION.md](LEGACY_4.4_MIGRATION.md)。
- `minSdk = 19`、`multiDexEnabled = true`、主题 `Theme.AppCompat.NoActionBar`。

## 二、构建 / 安装

```bash
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk（sdkVersion=19，ABI arm64-v8a + armv7）
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

发版：同 master，`assembleRelease` 读 `local.properties` 的签名；CI 推 `v*` 标签出签名 APK。

## 三、代码位置

| 层 | 位置 |
|---|---|
| 入口 / 路由 | `com/moda/tv/MainActivity.kt`、`legacy/ui/LegacyRouter.kt` |
| 屏幕 | `legacy/ui/{Home,Detail,Player,Library,Settings,Search,AuthGate}Screen.kt` |
| 组件 | `legacy/ui/components/{LegacyImage,LegacyQr}.kt`（对应 master 的 RemoteImage / QrCode） |
| 状态垫片 | `legacy/state/LegacyState.kt`（替代 Compose 的 mutableState*） |
| 更新弹窗类型 | `ui/UpdateUiTypes.kt`（纯类型，原在 UpdateDialog.kt） |

## 四、遥控器六键（各屏语义）

- 首页：上下在「tab 行 / 动作行 / 卡片墙」之间移动，左右切 tab/动作，确认进详情；返回弹退出确认。
- 详情：上下左右在选集网格移动，确认起播；返回上一屏。
- 播放：确认=播放/暂停，左/右=-10s/+10s，返回=先 flush 进度再出栈。
- 列表/设置/搜索：标准 D-Pad 焦点移动，返回出栈。

## 五、已验证（Android TV 1080p / API33 / arm64 模拟器）

- 授权门（扫码二维码本地生成 + 轮询 + 刷新）、首页（tab 焦点/切换、卡片墙、首焦点落卡片、动作行）、
  详情（选集网格、**收藏**、续播角标）、设置（**清理确认弹窗**）、历史、已看完、收藏、搜索（真实热词接口）。
- 播放：用本地 HTTP 测试流实测 IJK **首帧解码 + 出画**、进度条/时间、**确认暂停**（暂停前后逐帧相同）、
  **右键 +10s**、播完进「已看完」（95% 完成线 + 落盘）。
- 返回链：播放→详情→首页；首页返回弹「退出 ModaTv？」确认。
- `lintDebug` NewApi **0 error**；`assembleDebug` 通过；APK `sdkVersion=19`。

### API19 运行时说明（重要）

已安装 `system-images;android-19;default;armeabi-v7a`（armv7）并尝试启动，但本机模拟器 37.3 直接报
`FATAL | CPU Architecture 'arm' is not supported by the QEMU2 emulator`——新版 QEMU2 不再支持 32 位 ARM guest，
故 **API19 TV 运行时在本 Mac 上无法用模拟器验证**，只能靠 4.4 真盒子。上面的功能验证均在 API33 arm64 TV 镜像完成。

## 六、待真机确认

- **API19 真盒子**：4.4 的 TV 镜像只有 x86，Apple 芯片模拟器跑不了；需真机走查弱机软解与遥控器手感。
- **真实后端直链播放**：🟢 已实测通过——微信扫码授权后，首页/详情/播放全部走真实后端：
  首页真实片单、详情真实简介/主演/选集、起播拿到真实直链（IJK `first frame decoded` +
  `VIDEO_RENDERING_START`），画面右上 `960P`、进度 `00:05/01:34`、内嵌字幕正常。

## 七、Debug 走查工具（仅 debug 构建生效，release 无影响）

无后端/无授权时，可用演示数据在模拟器走查 UI：

```bash
adb shell am start -n com.moda.tv/.MainActivity --ez demo true
# 直达某屏：
adb shell am start -n com.moda.tv/.MainActivity --ez demo true --es route settings   # history/completed/favorites/search/detail/player
# 播放本地测试流：
adb shell am start -n com.moda.tv/.MainActivity --ez demo true --es route player --es url http://10.0.2.2:8000/sample.mp4
```

对应实现是 `TvViewModel.debugSeedDemo()`（`BuildConfig.DEBUG` 短路）+ `MainActivity` 读 intent extra。
如需彻底去掉，删除 `TvViewModel` 里 `debugMode/debugSeedDemo/loadDetail/startPlayer` 的 3 处 `if (debugMode)` 与
MainActivity 里的 demo intent 分支即可，不影响其它代码。

## 八、Release 就绪校验（已验证）

- `./gradlew clean assembleDebug assembleRelease lintDebug` 全部通过。
- Release 产物 `app/build/outputs/apk/release/ModaTv1.0.3.apk`（9.4MB）：
  - `sdkVersion=19`、`native-code: arm64-v8a armeabi-v7a`；
  - **签名 v1(JAR)+v2 均通过**——v1 是 Android 4.4 能识别并安装的前提（只有 v2 时 4.4 会拒装）；
  - `apksigner verify` 通过，证书 `CN=ModaTv`。
- 依赖审计（releaseRuntimeClasspath）：**无 `androidx.compose` / `media3` / `tv-material` 残留**；
  OkHttp `3.12.13`、DataStore `1.0.0`。
- Release 包装到 TV 模拟器实测：起授权门、无崩溃；调试演示数据只存在于 debug 构建（release 不带 `--ez demo` 分支生效）。

## 九、最终状态（本机可验证部分全部通过）

- 9 屏（首页/详情/播放/设置/历史/已看完/收藏/搜索）均按 master 版式 + 六键交互重做并逐屏与原版对拍；
- 播放：真实后端第1集 960P 出画（`first frame decoded` + `VIDEO_RENDERING_START`）+ 弹幕滚动 + OSD 十槽
  （播放暂停/清晰度/选集/倍速/弹幕/比例/解码/内核/片头/片尾）；
- 历史落盘闭环、收藏/已看完、设置子页、搜索（系统输入法）均实测；
- `assembleDebug` / `assembleRelease` 通过；`lintDebug` NewApi **0 error**；release v1+v2 签名可装 4.4；
- 关键 4.4 兼容修复：`setClipToOutline`(API21)→RoundedBitmapDrawable、ConcurrentHashMap.newKeySet/computeIfAbsent(API24)、
  OkHttp 4→3.12、DataStore 1.1→1.0、media3→IJK。

### 唯一未完成项

**在 API 19 真机上启动走通**：本机模拟器（37.3）QEMU2 不支持 32 位 ARM guest（android-19 armv7 启动报
`FATAL: CPU Architecture 'arm' is not supported`），且现无 4.4 真机接入。需用户提供 API 19 电视盒子
（adb）才能完成最后一步真机验收。其余 objective 均已达成。

## 十、UI 对齐记录（按反馈迭代）

- **卡片**：图片铺满（FIT_XY，不裁切）、标题浮在图片底部（带阴影、无暗色蒙版）、整卡 **12dp 圆角白框聚焦**；
  圆角由 `RoundedImageView` 在 View 层按 dp 裁，和聚焦框同半径，杜绝「边框吐出来」。
- **首页/搜索**：全图+浮层卡；**历史/已看完/收藏**：图下文字条 + 删除 + 集号；**详情**：左海报14dp + 44sp标题 +
  ▶继续播放 + 简介3行 + 心形收藏 + 文字选集卡；**设置**：菜单白底反色卡 + 摘要 + 箭头，子页行白底反色。
- **播放 OSD**：十控制槽（播放暂停/清晰度/选集/倍速/弹幕/比例/解码/内核/片头/片尾）+ 弹幕层 + 分层返回。
- 修复过的坑：图片被裁底（改 FIT_XY/真实比例）、圆角与边框半径不一致（View 级裁剪）、搜索空输入误用带引号提示串、
  首页角标缺失（旧缓存 categoryType=0，刷新恢复）。

> 全部改动 `assembleDebug/Release` 通过、`lintDebug` NewApi **0 error**；release `minSdk=19`、arm64+armv7、v1+v2 签名。
