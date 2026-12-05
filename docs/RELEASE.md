# 发版与签名

给维护者看的操作手册：怎么把 APK 从 GitHub Actions 打出来挂到 Release，以及那个「证书」到底是什么、
放在哪、丢了怎么办。

---

## 先搞清楚证书是干嘛的

Android 要求每个 APK 都有签名。签名做两件**互不相干**的事：

1. **证明这个包没被改过**——系统装包时校验签名，改过的包装不上。
2. **认人（更重要的那件）**——升级安装时，系统要求新包的签名和已装旧包**完全一致**，
   不一致就报 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`，用户只能先卸载（数据、历史、收藏全没）。

所以密钥必须是**一份固定的、长期复用的**文件，绝不能每次构建现生成。这也解释了为什么
「在 CI 上用 debug 签名」是坑：GitHub 的 runner 每次都是全新机器，AGP 会现场生成了一个
新的 `debug.keystore`，于是每跑一次 Actions 签出来的包签名都不同，盒子上的旧版就再也盖不掉了。

密钥文件本身（`.jks`）**不进仓库**（`.gitignore` 挡了 `*.jks` / `*.keystore` / `/keys/`）。
仓库是公开的，一旦提交，任何拿到它的人都能签一个「看起来是你发的」升级包。所以它只存在两个地方：
本机的 `keys/modatv-release.jks`（工作树内但被 ignore，路径相对工程根），和 GitHub 仓库的 Secrets。

> 放在工作树里是**可用性**的取舍：回滚/找文件方便，代价是它离一次 `git add -f` 或一次
> ignore 规则改错只有一步。别在仓库目录里 `git add .` 之后不看 `git status` 就提交。

---

## 一、生成密钥（只做一次，做完备份）

在**自己电脑**上跑，在工程根目录下执行（路径相对工程根，与本仓库 `local.properties` 的写法一致）：

```bash
keytool -genkeypair -v \
  -keystore keys/modatv-release.jks \
  -alias modatv \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storetype JKS
```

- `-alias modatv`：密钥别名，后面 Secrets 里的 `KEY_ALIAS` 就是它。
- `-validity 10000`：约 27 年。Google Play 要求至少到 2033 年，侧载没硬性要求，
  但签名过期后同样装不了新版，别贪短。
- 会问你两件事：keystore 密码（`storePassword`）和 key 密码（`keyPassword`）。
  **两个都填成同一个值最省事**，然后记进密码管理器。

> ⚠️ 这个 `.jks` 文件 + 两个密码 = 你的发布身份。丢了就再也发不出能覆盖升级的包
> （只能让用户卸载重装，或者换 `applicationId` 当新应用发）。备份到至少两个地方，
> 别只留在这台机器上。

## 二、转成 base64

Secrets 只能存文本，所以把二进制密钥编码成一行 base64：

```bash
# macOS
base64 -i keys/modatv-release.jks | pbcopy

# Linux
base64 -w 0 keys/modatv-release.jks
```

`pbcopy` 已经把内容放进剪贴板了，下一步直接粘。**别把这段文本贴进任何聊天窗口或提交。**

## 三、配置 4 个 GitHub Secrets

仓库页面 → **Settings → Secrets and variables → Actions → New repository secret**，
逐个添加：

| Secret 名字 | 值 | 说明 |
| --- | --- | --- |
| `KEYSTORE_BASE64` | 第二步那一整行 base64 | 唯一必须的密钥项，缺了 workflow 直接报错退出 |
| `KEYSTORE_PASSWORD` | keytool 问的 keystore 密码 | |
| `KEY_ALIAS` | `modatv` | 就是 `-alias` 那个值 |
| `KEY_PASSWORD` | key 密码 | 和上面填一样就是同一个值 |

> 授权码 / 账号会话令牌 / 指纹**都不是**构建期 Secret：账号会话令牌是用户用微信扫码、在手机上确认后
> 由后端下发的运行时值；授权码只在账号未激活时、扫码之后就地填一次，不落进任何文件；
> 指纹同样运行时才有值，CI 也不需要知道。

## 四、发版

> 发版前先在 `docs/release-notes/v<版本>.md` 写好更新日志（格式见 CONTRIBUTING.md「发版说明（更新日志）」）。
> 更新日志是**给用户看的**；没写也不阻断发版，更新内容留空即可（客户端显示「这一版没有填写更新说明」）。

```bash
git tag v1.0.1
git push origin v1.0.1
```

workflow（`.github/workflows/android-release.yml`）会：

1. 解出 `KEYSTORE_BASE64` 到 runner 的临时目录；
2. 生成一份**临时的** `local.properties`（runner 用完即弃，不提交、不进 artifact），
   把签名密钥路径和密码写进去 —— 和本地开发是同一条注入路径，`app/build.gradle.kts` 里没有第二套逻辑；
   热词凭据是代码常量（`data/Repo.kt`），CI 不需要配、也无从配；
3. `./gradlew assembleRelease`，版本号从 tag 推导：`v1.0.1` → `versionName=1.0.1`，
   `versionCode` 按同一条公式算成 `10001`（major*10000 + minor*100 + patch，每段 < 100），
   不再用 run number：试跑也占号会让发版的号跳变，且没法用 tag 复算；
4. 用 `apksigner verify` **校验产物真的被签了**——签名配置是可选的，不验的话缺 secrets 时会
   静默产出一个装不上的 unsigned 包；
5. 把 `ModaTv1.0.1.apk` 与 `version.json`（版本名的机器可读票据）挂到 GitHub Release，
   同时留一份 Actions artifact。`version.json` 不是可选项：客户端靠它判「有没有新版」，
   缺了就只能回落到版本名比较。

手动试跑：Actions 页面 → 左侧 **Release APK** → **Run workflow**。
这种运行没有 tag，产物版本号是 `<最新 tag>-dev.<run number>`（如 `1.0.2-dev.37`，
`versionCode` 仍按同一条公式只取基准版本那段算），**不会**创建 Release，只留 artifact。

## 五、本地也打签名包

`local.properties`（已 gitignore）里补四行，值和你配的 Secrets 一致：

```properties
modatv.keystoreFile=keys/modatv-release.jks
modatv.keystorePassword=你的keystore密码
modatv.keyAlias=modatv
modatv.keyPassword=你的key密码
```

然后 `./gradlew assembleRelease`，产物是已签名的
`app/build/outputs/apk/release/ModaTv<版本>.apk`（例如 `ModaTv1.0.1.apk`）。

> 本地产物的版本号取**最新 tag 的编码 +1**（最新 tag 是 `v1.0.2` 就是 `1.0.2 / 10003`），
> 比 CI 那一版高一位——这样本地包永远能覆盖安装到已升级的设备上，不必先卸载。
> 要和线上包完全一致的版本号时，自己带上 `-Pmodatv.versionName=1.0.2 -Pmodatv.versionCode=10002`。

不写这四行也能编——产物**同名**（`ModaTv<版本>.apk`）但**未签名**，装不上。
名字不再区分签没签，唯一判据是 `apksigner verify`（对未签名包返回非 0）。
这是有意的：只想看看 release 编译结果时，不必先造密钥。

---

## 常见问题

**Q：换机器 / 换仓库，包签名会变吗？**
只要用的还是同一个 `.jks`，签名就不变。签名认的是密钥文件，不是机器、不是仓库。

**Q：Release 页的包和本地打的不一样，会互相冲突吗？**
签名一致就不冲突，可以直接覆盖安装。两边版本号不同的话，装的必须是 `versionCode` 更大的那个才行
（Android 不允许降级覆盖，`adb install -r -d` 除外）。

**Q：密钥泄露了怎么办？**
泄的是「能冒充你发升级包」的能力。Google Play 之外的侧载应用没有吊销机制，
只能：换新密钥 + 换 `applicationId` 当新应用发，并通知用户卸载旧包。
所以别把 `.jks` 提交进仓库，也别贴到聊天里——`.githooks/pre-commit` 会拦长密钥串，但拦不住你手动复制。

**Q：第一次装签名版，报「应用未安装 / 签名不一致」？**
你这台盒子上现在装的应该是用 Android Studio 的 `~/.android/debug.keystore` 签的 debug 包，
它的签名和你新建的 release 密钥无关，所以**装不上、只能先卸载一次**。
卸载会连带清掉该应用的私有数据（历史 / 收藏 / 已看完 / 播放设置都存在 DataStore 里）——
这是首次从 debug 签名切到发布签名的唯一一次代价，之后就再也不会有。

**Q：Actions 报「缺少 secret KEYSTORE_BASE64」？**
Secrets 配在**仓库**级而不是 fork / 组织级，且只能在 Settings 页面加，不能写进 workflow 文件。
加完无需重启，重新跑一次即可。

**Q：为什么不用 GitHub 的签名服务？**
那套是给 Google Play App Signing / 内部分发用的，需要 Play 账号和 App Bundle。
本项目是侧载到电视盒子，一个自建密钥 + Secrets 就是最短路径。

---

## 客户端更新功能依赖的发版契约

设置页的「检查更新」把本仓库的 Release 当成一个**接口**来读，下面四条就是它的字段定义。
改动其中任何一条都等于对已装机用户做了不兼容变更——老客户端不会报错，只会静默地永远显示「已是最新」。

1. **tag 必须是 `vX.Y.Z`**（例如 `v1.0.3`）。客户端从 tag 里解析三段数字做版本比较，
   `1.0.3`、`v1.0`、`v1.0.3-beta` 这类形态解析失败，等于这次发版对客户端不存在。
2. **Release 必须由 CI 创建**（推 tag 触发 `.github/workflows/android-release.yml`）。
   不要在网页上手工建 Release 或手改正文：客户端展示的更新日志来自 `docs/release-notes/<tag>.md`
   （CI 取它当正文；没有该文件时正文为空、不阻断发版），手改网页正文会被下一次发版覆盖，也容易和真实产物脱钩。
3. **asset 文件名固定为 `ModaTv<version>.apk`**（例如 `ModaTv1.0.3.apk`，**没有** `v` 前缀、**没有**连字符）。
   客户端的下载地址是按这个模板拼出来的，不是扫描 asset 列表，改名即 404。
4. **客户端读 `https://github.com/LuMuddy/ModaTv/releases.atom`** 取版本号与更新日志，
   再从同一 Release 的 asset **经 `https://ghfast.top` 镜像**下载 APK——直连 GitHub
   在电视盒子上多半超时，镜像前缀是刻意的稳定性设计，不是临时调试残留。

> **改动其中任一条必须同步改 `data/UpdateSource.kt`**（atom 解析、下载 URL 拼接、版本比较都在那里）。
> 只改 workflow 或只改文档，客户端会在下一次发版后无声失效。
