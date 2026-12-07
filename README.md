# 客厅投屏（Android TV 接收端）

面向索尼 BRAVIA（Android TV / Google TV）的投屏接收 App，支持：

- **AirPlay**：iPhone / iPad 控制中心「屏幕镜像」、AirPlay 视频/音频推送
- **DLNA / UPnP**：安卓视频 App 的「TV / 投屏」推送（DMR）
- **遥控器操作**：待机页、设置页、投屏控制条全部可用 D-pad 操作
- **中文界面**，横屏电视大字号布局

> 本项目以 [jqssun/android-airplay-server](https://github.com/jqssun/android-airplay-server)（GPL-3.0）为底座：保留其 UxPlay + JNI 的 AirPlay 引擎与渲染管线，重写电视端 UI，并新增 DLNA MediaRenderer。整体以 **GPL-3.0** 发布。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 语言 / UI | Kotlin 2.2、Jetpack Compose（Material 3）、Compose for TV 焦点体系 |
| 架构 | 单 Activity + 前台 Service，Hilt 依赖注入，DataStore/SharedPreferences 设置 |
| AirPlay | UxPlay（C/C++）+ JNI，MediaCodec 硬解，Oboe / AudioTrack 音频，ExoPlayer 播放 HLS |
| DLNA | 自实现 UPnP MediaRenderer（SSDP + HTTP/SOAP/GENA），ExoPlayer 播放 |
| 构建 | Gradle 9.8.1 + AGP 9.4.1 + CMake/NDK 27，仅 arm64-v8a |

## 目标设备

| 项 | 值 |
| --- | --- |
| 机型 | 索尼 XR-75X90L（Google TV）及其它 Android TV 8.0+ 设备 |
| ABI | arm64-v8a |
| 系统 | minSdk 23，targetSdk 36，实测建议 Android 9+ |
| 安装 | 侧载 APK，不依赖 Google Play |

## 功能说明

### AirPlay（UxPlay + MediaCodec）

- 协议与 FairPlay 握手由 UxPlay 完成，视频经 MediaCodec 硬解后渲染到 SurfaceView，音频走 Oboe/AudioTrack，HLS 推流用 ExoPlayer 播放。
- 端口默认 7000；若被电视自带 AirPlay 占用，自动回退 7100 / 7200。
- mDNS 服务名带「（投屏）」后缀，避免与系统自带接收端混淆。

### DLNA（自实现 MediaRenderer）

- SSDP（UDP 1900）+ HTTP 描述/控制/事件，设备类型 `MediaRenderer:1`，`DMR-1.50`。
- 服务：`AVTransport:1`、`RenderingControl:1`、`ConnectionManager:1`，支持播放/暂停/停止/进度跳转/音量/静音与 GENA 事件。
- 播放使用 ExoPlayer，支持 HTTP 渐进、HLS、常见封装与编码。

### 已知限制

- 不支持 DRM 内容（Apple TV App、受保护流媒体）。
- 不支持 Miracast（系统级 WFD 能力，侧载 App 无法完整实现）。
- 电视同时内置 AirPlay/DLNA，手机端可能看到两个设备，请选择带「（投屏）」后缀的本应用。

## 构建

### 环境

- macOS / Linux，JDK 17+（CI 使用 JDK 21）
- Android SDK Platform 36、Build-Tools 36、NDK `27.0.12077973`、CMake 3.22+
- Gradle 9.8.1（仓库自带 wrapper；国内网络可把发行包放到 `~/.gradle/wrapper/dists/` 下）

### 原生依赖

`app/src/main/cpp/third_party/` 下需要以下源码（已按上游固定提交拉取）：

| 目录 | 来源 | 提交 |
| --- | --- | --- |
| `UxPlay` | https://github.com/FDH2/UxPlay | `df67c212` |
| `ffmpeg` | https://github.com/FFmpeg/FFmpeg | `38b88335` |
| `libplist` | https://github.com/libimobiledevice/libplist | `f41b1ea6` |
| `openssl-cmake` | https://github.com/viaduck/openssl-cmake | `4edd36a8` |

克隆仓库时建议一并拉取子模块：

```bash
git clone --recurse-submodules <仓库地址>
# 已克隆但未拉子模块时
git submodule update --init --recursive
```

若子模块目录缺失，也可手动重新初始化：

```bash
cd app/src/main/cpp/third_party
git clone https://github.com/FDH2/UxPlay.git && git -C UxPlay checkout df67c212
git clone https://github.com/FFmpeg/FFmpeg.git ffmpeg && git -C ffmpeg checkout 38b88335
git clone https://github.com/libimobiledevice/libplist.git && git -C libplist checkout f41b1ea6
git clone https://github.com/viaduck/openssl-cmake.git && git -C openssl-cmake checkout 4edd36a8
```

### 编译命令

```bash
./gradlew :app:assembleDebug          # 调试包
./gradlew :app:assembleRelease        # 发布包（需签名配置）
./gradlew :app:testDebugUnitTest      # DLNA 协议单元测试
```

产物：

- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release.apk`

另有带 HWASan + UBSan 的原生调试构建：`./gradlew :app:assembleSanitize`。

### 持续集成

`.github/workflows/apk.yml` 在推送到 `release/**` 分支、打 `v*.*.*` 标签或手动触发时，自动构建 debug/release APK 并发布到 GitHub Release。签名文件与 `local.properties` 由仓库 Secrets（`STORE`、`LOCAL`，base64）注入。

### 签名

`keystore/tvcast-release.jks` 为本地自签名证书（仅供个人侧载），`local.properties` 中配置：

```properties
sdk.dir=/path/to/Android/sdk
storeFile=/absolute/path/keystore/tvcast-release.jks
storePassword=******
keyAlias=tvcast
keyPassword=******
```

参考 `local.properties.example`。请勿把真实口令提交到公开仓库。

## 安装与使用

详见 [docs/安装与使用.md](docs/安装与使用.md)。

简要步骤：

1. 电视开启「未知来源」安装，或 `adb install -r app-debug.apk`。
2. 打开应用，确认首页显示「网络已连接」与 IP。
3. iPhone：控制中心 → 屏幕镜像 → 选择「客厅电视（投屏）」。
4. 安卓：视频 App → TV/投屏 → 选择「客厅电视」。

## 目录结构

```
app/src/main/kotlin/io/github/jqssun/airplay/
├── MainActivity.kt              # 入口，绑定 AirPlay 服务、启动 DLNA 服务
├── Prefs.kt                     # 设置项（设备名/画面比例/音量/DLNA 开关等）
├── service/AirPlayService.kt    # AirPlay 引擎服务（复用上游，含端口回退）
├── dlna/                        # 新增 DLNA MediaRenderer
│   ├── SsdpServer.kt            # SSDP 发现
│   ├── DlnaHttpServer.kt        # HTTP 描述/控制/事件
│   ├── DlnaXml.kt               # 描述/SCPD/SOAP/GENA 报文
│   ├── SoapHandler.kt           # AVTransport/RenderingControl/ConnectionManager
│   ├── GenaSubscriptions.kt     # 事件订阅
│   ├── DlnaServer.kt            # 编排 + ExoPlayer
│   └── DlnaService.kt           # 前台服务
└── ui/tv/                       # 电视端 UI
    ├── ReceiverApp.kt           # 根导航
    ├── TvUi.kt                  # 主题/组件/首页/关于
    ├── TvSettings.kt            # 设置页
    └── TvPlayback.kt            # 镜像/视频/DLNA 全屏与控制条
```

## 测试

```bash
./gradlew :app:testDebugUnitTest
```

DLNA 协议层单元测试覆盖时间格式、DIDL-Lite 解析、SOAP 动作解析、设备描述/SCPD 与 GENA 事件等。真机验收清单见[测试报告](docs/测试报告.md)。

## 文档

- [安装与使用](docs/安装与使用.md)
- [测试报告](docs/测试报告.md)
- [开源组件与许可证](docs/开源组件与许可证.md)

## 许可证

本项目以 GPL-3.0 发布，包含并修改了 jqssun/android-airplay-server（GPL-3.0）与 UxPlay（GPL-3.0）。原始版权归各上游作者所有。
