![Findroid 弹幕版](images/findroid-banner.png)

# Findroid 弹幕版

![License](https://img.shields.io/badge/license-GPLv3-blue?style=for-the-badge)

![Platform](https://img.shields.io/badge/platform-Android%20%7C%20Android%20TV-green?style=for-the-badge)

![Version](https://img.shields.io/badge/version-1.2.1-orange?style=for-the-badge)

基于 [Findroid](https://github.com/jarnedemeulemeester/findroid) 深度定制的第三方 Jellyfin 安卓客户端，在保留原版全部能力的基础上，**新增了播放弹幕、播放信息面板**等特性，并针对 ExoPlayer 和 mpv 两种播放内核做了优化。

> **提示**：本项目为个人定制版本，包名与原版保持一致（`dev.jdtech.jellyfin`），但签名不同，无法直接覆盖安装官方版。
>
> **分支说明**：`danmu` 分支使用自研 Compose Canvas 弹幕渲染；`poc/danmaku-flame-master` 分支为 DanmakuFlameMaster 引擎替换的最小 PoC，分支改动详见 [README-DFM-PoC.md](README-DFM-PoC.md)。下文除特别注明外，以 `danmu` 分支为准。

## 目录

- [新增特性](#新增特性)
- [弹幕使用前提](#弹幕使用前提)
- [弹幕设置说明](#弹幕设置说明)
- [播放信息面板](#播放信息面板)
- [原版功能](#原版功能)
- [项目范围](#项目范围)
- [安装](#安装)
- [从源码构建](#从源码构建)
- [常见问题](#常见问题)
- [致谢与许可](#致谢与许可)
- [DFM PoC 分支说明](README-DFM-PoC.md)

## 新增特性

### 弹幕播放

- **读取服务器弹幕**：连接 Jellyfin 后，自动读取视频文件夹下与视频**同名**的 XML 弹幕文件并渲染，兼容 Bilibili 风格 XML 格式。
- **两种获取来源**（按优先级）：
  1. 服务器安装了 [`jellyfin-plugin-danmu`](https://github.com/cxfksword/jellyfin-plugin-danmu) 插件时，通过 `/api/danmu/{itemId}/raw` 获取；
  2. 回退方案：读取视频所在目录中、被 Jellyfin 索引为媒体项的同名 `.xml` 文件。
- **双播放内核支持**：ExoPlayer 与 mpv 均可用，弹幕只依赖 Media3 `Player` 接口。
- **流畅渲染**（`danmu` 分支）：
  - 与屏幕刷新同步（`withFrameNanos`）逐帧推进，不阻塞解码；
  - 每条弹幕描边与填充复用同一个 Paint，减少绘制调用；
  - 屏蔽词过滤、轨道分配、文本测量只在设置变化时重算，帧循环内只做二分查找和绘制。
- **智能防重叠**：`danmu` 分支参考 B 站的轨道分区策略——顶部固定、滚动、底部固定各占独立区域；轨道全忙时丢弃而非叠加，密集段落依然清晰；滚动弹幕仅在**完全离屏后**才释放轨道。`poc/danmaku-flame-master` 分支则由 DFM 的防重叠过滤器与动态行数上限实现。

### 播放信息面板

播放页点击 ⓘ 按钮，弹出半透明信息卡片，**30 秒后自动消失**，可随时点击收起/展开或关闭：

- **播放方式**：直连 / 转码、播放器内核（ExoPlayer / mpv）、当前码率、缓冲进度、播放进度；
- **媒体源**：源名称、协议、容器格式、文件大小、源码率；
- **视频**：编码 + Profile、分辨率、帧率、动态范围（HDR / 杜比视界）、视频流码率；
- **音频**：编码、声道、采样率、语言、音频流码率；
- **字幕**：字幕语言列表。

实时数据每秒刷新一次。

### 其他优化

- **mpv 卡顿修复**：将 `time-pos` 观察格式从 `INT64` 改为 `DOUBLE`，并用单调时钟做位置插值，解决弹幕每秒跳一次、严重卡顿的问题。
- **弹幕全局统一**：字号不再跟随 XML 中每条弹幕的声明，统一由播放器设置决定，默认取最小值（50%）。

## 弹幕使用前提

> ⚠️ 原版 Jellyfin 不会把任意 `.xml` 边车文件索引为媒体项，也没有按服务器绝对路径下载任意文件的公开 API。因此要读取「视频文件夹下同名的 XML」，服务器需满足以下**任一**条件：

1. **（推荐）安装 danmu 插件**

   在 Jellyfin 服务器安装 [`jellyfin-plugin-danmu`](https://github.com/cxfksword/jellyfin-plugin-danmu)。插件会把同名 XML 通过 `/api/danmu/{itemId}/raw` 暴露给客户端，这是最可靠、无需额外配置的方式。
2. **让 XML 被 Jellyfin 索引**

   将 XML 文件放在视频同一目录、与视频**同名**（例如 `电影.mkv` 对应 `电影.xml`），并确保 Jellyfin 的媒体库扫描将其识别为媒体项。客户端会回退搜索父目录中的同名 `.xml` 项。

弹幕文件格式为 Bilibili XML，示例：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<i>
  <chatserver>chat.bilibili.com</chatserver>
  <d p="0.0,1,25,16777215,0,0,0,0">第一条弹幕</d>
  <d p="1.5,5,25,16777215,0,0,0,0">顶部固定弹幕</d>
</i>
```

`p` 属性第二位为模式：`1` 滚动、`4` 底部固定、`5` 顶部固定、`6` 反向滚动。

## 弹幕设置说明

设置入口位于**播放页控制栏的弹幕按钮**（设置 → 播放器中已移除旧入口，避免在两处配置不一致）：

| 设置项    | 范围          | 默认值     | 说明                    |
| ------ | ----------- | ------- | --------------------- |
| 显示弹幕   | 开 / 关       | 开       | 一键关闭弹幕渲染              |
| 字体大小   | 50% – 200%  | **50%** | 全局统一字号，行高随之联动         |
| 弹幕速度   | 50% – 200%  | 100%    | 倍率越大滚动越快              |
| 弹幕不透明度 | 0% – 100%   | 100%    | 调节弹幕透明度               |
| 时间偏移   | −30s – +30s | 0s      | 每次 0.5 秒步进，校正音画/弹幕不同步 |
| 屏蔽词    | 自定义         | 空       | 包含任意屏蔽词的弹幕不显示，不区分大小写  |
| 恢复默认   | —           | —       | 一键恢复上述默认值             |

所有设置通过 `AppPreferences` 持久化，下次播放自动沿用。

## 播放信息面板

- **入口**：播放控制栏的 ⓘ 按钮（手机端在弹幕按钮旁，TV 端在媒体操作区）。
- **自动关闭**：显示 30 秒后自动消失，点击面板可立即关闭。
- **折叠**：标题栏右上角 Chevron 按钮可收起/展开；折叠后仍保留播放方式、当前码率、播放进度三项关键信息，不遮挡画面。
- **转码判定**：以实际播放的流地址为准（`Static=true` 为原文件直连，`Static=false` 或 `transcode` 路径为服务器转码），避免 Jellyfin 返回的 `transcodingUrl` 字段造成误判。

## 原版功能

- 完全原生安卓界面，支持电影、剧集、季、集
- 仅直连播放（不转码）
- 离线播放 / 下载
- **ExoPlayer**：H.263 / H.264 / H.265 / VP8 / VP9 / AV1；Vorbis / Opus / FLAC / ALAC / PCM / MP3 / AAC / AC-3 / E-AC-3 / DTS / DTS-HD / TrueHD；SRT / VTT / SSA/ASS / PGSSUB
- **mpv**：mkv / mov / mp4 / avi；H.264 / H.265 / H.266 / VP8 / VP9 / AV1；Opus / FLAC / MP3 / AAC / AC-3 / E-AC-3 / TrueHD / DTS / DTS-HD；SRT / VTT / SSA/ASS / DVDSUB；可强制软解
- 画中画（PiP）
- 媒体章节：时间轴标记、手势跳转
- Trickplay 缩略图预览
- 媒体片段：跳过片头按钮、自动跳过
- 安卓 TV 支持

## 项目范围

Findroid 刻意保持简单：只播放官方 Jellyfin 服务器上的电影和剧集，不做其他媒体类型。关于「将新增 / 可能新增 / 永不新增」的功能边界，见 [docs/scope.md](docs/scope.md) 与 [AGENTS.md](AGENTS.md)。

## 安装

### 下载 APK

编译产物位于 `app/phone/build/outputs/apk/libre/release/` 与 `app/tv/build/outputs/apk/libre/release/`，按 ABI 区分：

| 文件                                      | 适用设备           |
| --------------------------------------- | -------------- |
| `findroid-v1.2.1-libre-arm64-v8a.apk`   | 绝大多数现代手机（推荐）   |
| `findroid-v1.2.1-libre-armeabi-v7a.apk` | 老旧 32 位 ARM 设备 |
| `findroid-v1.2.1-libre-x86_64.apk`      | x86 平板 / 模拟器   |
| `findroid-v1.2.1-libre-x86.apk`         | 32 位 x86 模拟器   |

TV 端文件名格式为 `tv-libre-<abi>-release.apk`。`poc/danmaku-flame-master` 分支默认只产出 `findroid-v1.2.1-libre-arm64-v8a.apk`。

> 不确定设备 ABI 可执行 `adb shell getprop ro.product.cpu.abi` 查询；普通手机选 `arm64-v8a` 即可。

### 安装注意事项

1. **包名相同但签名不同**：release 包使用正式包名 `dev.jdtech.jellyfin`，与官方版签名不一致，Android 不允许覆盖安装。若设备已装官方 Findroid，**需先卸载**才能安装本版本。
2. **与 debug 版可共存**：debug 变体带 `.debug` 后缀（`dev.jdtech.jellyfin.debug`），可与官方版、release 版同时安装，适合不想卸载官方版时使用。
3. **安卓版本**：最低 Android 10（API 29）。

## 从源码构建

### 环境要求

- JDK 21
- Android SDK（compileSdk 37，build-tools 37.0.0）
- Gradle 9.9.4（项目 wrapper）

### 签名配置

release 变体已配置签名，但需要本地提供 keystore（**密钥文件不会提交到仓库**）：

1. 将签名文件放置于项目根目录：
   - `keystore/findroid-release.jks`
   - `keystore.properties`（格式如下）

```properties
storeFile=keystore/findroid-release.jks
storePassword=<你的 store 密码>
keyAlias=findroid
keyPassword=<你的 key 密码>
```

1. 两个文件均已加入 `.gitignore`。**换机器构建时必须同时携带这两个文件**，否则 release 构建会失败；丢失 keystore 将无法发布同签名的更新。

### 构建命令

```bash
# release（默认，已配置签名；仅打包 64 位 arm 手机版）
gradle :app:phone:assembleLibreRelease -Pandroid.injected.build.abi=arm64-v8a

# 如需 TV 或其他 ABI，可去掉 abi 参数后单独组装
gradle :app:phone:assembleLibreRelease :app:tv:assembleLibreRelease

# debug（供调试使用，包名带 .debug 后缀）
gradle :app:phone:assembleLibreDebug :app:tv:assembleLibreDebug

# 代码格式检查 / 格式化
gradle ktfmtCheck
gradle ktfmtFormat
```

首次构建需联网下载依赖，release 变体含 R8 混淆，耗时较长（约 10 分钟）。产物路径：

- `app/phone/build/outputs/apk/libre/release/`
- `app/tv/build/outputs/apk/libre/release/`

## 常见问题

**Q：播放视频时没有弹幕？**  
A：按以下顺序排查：

1. 服务器是否安装了 `jellyfin-plugin-danmu` 插件，或同名 XML 是否被 Jellyfin 索引；
2. XML 文件名是否与视频文件名完全一致（不含扩展名）、是否在同一目录；
3. 播放页弹幕设置中的「显示弹幕」是否开启；
4. 屏蔽词是否误伤了弹幕内容。

**Q：弹幕字号和 XML 里写的不一样？**  
A：这是设计行为。所有弹幕字号由播放器设置统一决定（全局设置），不再跟随 XML 每条弹幕的声明。可在弹幕设置中调整「字体大小」。

**Q：弹幕在密集段变少了？**  
A：弹幕轨道全忙时会丢弃超出容量的弹幕，而不是叠加导致糊成一团（与 B 站行为一致）。可调小字体（增加轨道数）或提高弹幕速度（加快轨道释放）来容纳更多。

**Q：播放信息里一直显示「转码播放」？**  
A：已修复该误判。现在只根据实际播放 URL 判定：`Static=true` 为直连，`Static=false` 或 `transcode` 为转码。若仍显示转码，说明服务器确实返回了转码流地址。

**Q：安装时提示「应用未安装」？**  
A：通常是签名冲突。本版本与官方版签名不同，需先卸载官方版；或改用带 `.debug` 后缀的 debug 包共存安装。

**Q：切换到 mpv 内核后弹幕卡顿？**  
A：已修复。mpv 的 `time-pos` 现在使用 `DOUBLE` 格式并做插值，弹幕可平滑跟随播放进度。

## 致谢与许可

- 上游项目：[jarnedemeulemeester/findroid](https://github.com/jarnedemeulemeester/findroid)
- 弹幕插件：[cxfksword/jellyfin-plugin-danmu](https://github.com/cxfksword/jellyfin-plugin-danmu)
- 本项目沿用上游的 [GPLv3](LICENSE) 许可证。

Logo 由 Jellyfin 标志与 Android 机器人组合而成。Android 机器人基于 Google 创作并分享的作品修改，遵循 Creative Commons 3.0 Attribution License 使用。Android 是 Google LLC 的商标；Google Play 及 Google Play 标志是 Google LLC 的商标。
