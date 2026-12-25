# Findroid 弹幕版 · DanmakuFlameMaster PoC 分支

![Branch](https://img.shields.io/badge/branch-poc%2Fdanmaku--flame--master-purple?style=for-the-badge)
![Engine](https://img.shields.io/badge/danmaku-DanmakuFlameMaster-orange?style=for-the-badge)
![Platform](https://img.shields.io/badge/platform-Android%20%7C%20Android%20TV-green?style=for-the-badge)

本分支用于验证 **用成熟的 [DanmakuFlameMaster](https://github.com/fengymi/DanmakuFlameMaster)（DFM）替换自研 Compose Canvas 弹幕渲染层** 的可行性（B 方案最小 PoC）。

设计原则：**只换渲染引擎，不动数据层与交互层**。Jellyfin XML 获取与解析、弹幕设置面板、播放信息面板、mpv 时间同步修复等全部沿用 `danmu` 分支，包名保持 `dev.jdtech.jellyfin`。

> 主项目说明见 [README.md](README.md)。本文件只记录 `poc/danmaku-flame-master` 相对 `danmu` 分支的改动。

## 目录

- [分支关系](#分支关系)
- [改动清单](#改动清单)
- [接入方案](#接入方案)
- [关键问题与修复记录](#关键问题与修复记录)
- [构建与产物](#构建与产物)
- [与自研渲染版对比](#与自研渲染版对比)
- [当前状态与后续待办](#当前状态与后续待办)
- [致谢与许可](#致谢与许可)

## 分支关系

```text
main
 └── danmu                     自研 Compose Canvas 弹幕渲染（完整功能版）
      └── poc/danmaku-flame-master    ← 本分支，仅替换渲染层
```

分支独有提交（按时间正序）：

| 提交       | 说明                                             |
| -------- | ---------------------------------------------- |
| `6f696b5b` | feat: PoC 接入 DanmakuFlameMaster 弹幕引擎             |
| `6df0e576` | fix: 修复 DFM PoC 版播放控制栏无法显示的问题             |
| `4b216dbc` | fix: 启动 DFM 绘制循环以显示弹幕并修正时间偏移设置          |
| `b3295da5` | fix: 修复 DFM 弹幕字号过小及调整设置后弹幕消失的问题          |
| `67e25d7d` | fix: 开启 DFM 防重叠与行数上限，解决密集弹幕叠字           |
| `8ef35479` | fix: 放宽 DFM 弹幕密度并统一滚动速度避免追尾重叠           |
| `1c04f146` | merge: 合并 danmu（含 main 最新代码）到 DFM PoC 分支 |

> 上游 `main` 已合并至 `8bb21834` 并同步到本分支：依赖升级到 Kotlin 2.5.0、Compose 1.13.1、Media3 1.11.2、Hilt 2.61、Gradle 9.9.4，同时引入 `AGENTS.md` 与 `docs/scope.md`；DFM 桥接层与引擎补丁均完整保留，零冲突合并。

相对 `danmu` 分支共 105 个文件变更，其中 88 个 Java 文件为 DFM 上游源码快照（含 1 处滚动速度补丁），业务侧改动集中在 4 个文件。

## 改动清单

### 新增模块 `:danmakuflamemaster`

- 来源：[`fengymi/DanmakuFlameMaster`](https://github.com/fengymi/DanmakuFlameMaster) master 快照，保留原始 `master.flame.danmaku` 包名与目录结构。
- `danmakuflamemaster/build.gradle.kts`：Android Library 模块，`namespace = "master.flame.danmaku"`，复用项目统一 `Versions` 中的 compileSdk / minSdk / buildToolsVersion；仅依赖 `androidx.annotation`。
  - release 变体关闭混淆（`isMinifyEnabled = false`），并注册 `staging` 变体以对齐项目其他模块。
  - 该 fork 相比上游原版的关键差异：提供 `DanmakuTimer.videoTime` 静态时间源，允许外部直接写入播放器进度，无需依赖 DFM 内部的系统时钟。
- **引擎补丁**：`danmakuflamemaster/src/main/java/master/flame/danmaku/danmaku/model/R2LDanmaku.java` 统一滚动弹幕的像素速度，修复长短弹幕同轨追尾（详见修复记录第 6 条）。
- `settings.gradle.kts`：新增 `include(":danmakuflamemaster")`。
- `gradle/libs.versions.toml`：新增 `androidx-annotation = 1.9.1`。
- `core/build.gradle.kts`：新增 `implementation(projects.danmakuflamemaster)`。

### 新增桥接层 `core/.../danmu/DanmuFlameOverlay.kt`

替代原 `DanmuOverlay`，把项目的 `DanmuComment` 与 `DanmuSettings` 适配为 DFM 的 `BaseDanmaku` / `DanmakuContext`，由 `DisposableEffect` 管理原生 `DanmakuView` 的完整生命周期。

### 播放页入口切换

| 文件 | 改动 |
| ---- | ---- |
| `app/phone/.../PlayerActivity.kt` | `DanmuOverlay(...)` → `DanmuFlameOverlay(container = playerView.findViewById(R.id.exo_content_frame), ...)` |
| `app/tv/.../PlayerScreen.kt` | 通过 `AndroidView` 的 `onViewCreated` 取得 `exo_content_frame` 存入 `danmuContainer` 状态，`onRelease` 置空，再传给 `DanmuFlameOverlay` |

### 保持不变的部分

- 数据层：`DanmuXmlParser`、`DanmuRepositoryImpl`（`/api/danmu/{id}/raw` 优先 + 同名 XML 回退）
- 设置：`DanmuSettings`、`AppPreferences`、`DanmuSettingsDialog`（B 站风格弹幕设置面板）
- 播放信息：`PlaybackInfoPanel`、转码状态判定
- 内核修复：mpv `time-pos` 改 `DOUBLE` + 单调时钟插值

## 接入方案

### 原生 View 挂载（绕开 Compose 触摸拦截）

`DanmakuView` **不通过 Compose `AndroidView` 承载**，而是作为原生 View 直接 `addView` 到 ExoPlayer 的 `exo_content_frame`（视频画面之上、控制栏之下），并设置：

```kotlin
isClickable = false
isFocusable = false
```

Compose 侧仍用 `DanmuFlameOverlay` 组合函数承载生命周期，但只负责创建、准备、同步与释放，不参与命中测试。

### 时间同步

每 16ms 将播放器当前位置写入 fork 提供的静态时间源：

```kotlin
DanmakuTimer.videoTime = currentPositionProvider()
```

`positionProvider` 通过 `rememberUpdatedState` 持有，避免 Compose 重组误触发 `DanmakuView` 重建。

### 数据与设置映射

`CommentDanmakuParser` 继承 `BaseDanmakuParser`，把 `DanmuComment` 转为 DFM 弹幕：

| 项目侧 | DFM 侧 |
| ------ | ------ |
| `mode = 1` / 其他 | `TYPE_SCROLL_RL` |
| `mode = 4` | `TYPE_FIX_BOTTOM` |
| `mode = 5` | `TYPE_FIX_TOP` |
| `mode = 6` | `TYPE_SCROLL_LR` |
| `time`（秒） | `item.time = time * 1000` |
| `color` | `item.textColor`，并按黑白自动取反描边色 |
| `fontSizeScale` | `25f * density * fontSizeScale`，限制 12–144 px，**忽略 XML 单条字号** |
| `settings.isBlocked()` | 构建阶段直接跳过，不进入绘制 |
| `settings.timeOffsetSeconds` | `view.setOffsetTime(offset * 1000)`，在 `prepare()` 之后调用 |
| `settings.speedScale` | `setScrollSpeedFactor()` |
| `settings.opacity` | `setDanmakuTransparency()` |

### 防重叠与密度控制

按视口高度与当前字号动态计算行数，字号调大时行数自动减少：

```kotlin
totalLines  = viewportHeight / (fontSize * 1.2f)
scrollLines = ((totalLines - 2 * 3) * 0.72f).toInt().coerceIn(6, 16)
fixedLines  = 3
```

同时显式开启：

- `preventOverlapping`：滚动左右、顶部/底部固定四种类型全部为 `true`（DFM 默认**允许重叠**）
- `setMaximumLines`：滚动 6–16 行、顶部/底部各 3 行
- `setMaximumVisibleSizeInScreen(0)`：关闭同屏数量限流，避免 `QuantityDanmakuFilter` 在密集段按时间间隔强制丢弃滚动弹幕；密度由行数上限与防重叠过滤器控制
- `setDuplicateMergingEnabled(true)`：合并短时间重复刷屏
- `setDanmakuMargin(0)`：不额外扩大碰撞判定边距

## 关键问题与修复记录

PoC 在真机联调中依次暴露并修复了 4 个 DFM 引擎行为差异，记录如下，便于后续维护：

### 1. 上下控制栏无法唤出（`6df0e576`）

- **现象**：进入播放页后点击屏幕，ExoPlayer 上下控制栏与手势全部失效。
- **根因**：Compose `AndroidView` 会自动注入 `pointerInteropFilter`，导致上层 `ComposeView` 吞掉全部触摸事件；自研 `DanmuOverlay` 是纯 Canvas，没有这个问题。
- **改法**：改为把 `DanmakuView` 原生挂到 `exo_content_frame`，设不拦截触摸与焦点。

### 2. 完全没有弹幕显示（`4b216dbc`）

- **根因**：`DrawHandler` 构造时 `mDanmakusVisible = true`，首次 `prepare()` 后 `show()` 直接 return；真正的绘制循环（`RESUME` → `UPDATE` → Choreographer 逐帧 + 缓存线程）只能由 `start()` 触发。PoC 只调了 `prepare()` + `show()`，数据加载了但一帧未画。另外 `setOffsetTime()` 在 `prepare()` 前调用时 `handler` 为 null，属于空操作。
- **改法**：`prepare()` → `setOffsetTime()` → `show()`，并通过 `DrawHandler.Callback.prepared()` 在 `PREPARE` 消息完成后 `post { start(0L) }`；顺序不能颠倒，否则 `start()` 内的 `removeCallbacksAndMessages(null)` 会清掉未处理的 `PREPARE` / `SHOW_DANMAKUS`。

### 3. 字体极小、调字号后弹幕消失（`b3295da5`）

- **字号极小**：DFM 的 `textSize` 是**像素值**，原代码直接写 `25f` 再叠加 `setScaleTextSize(0.5f)`，实际只有 12.5px ≈ 4.5dp。改为 `25f * density * fontSizeScale`，并停用 DFM 的静态缩放缓存。
- **调字号后消失**：旧实现复用 `DanmakuView` 实例，但每次设置变化 `onDispose` 会执行 `hide()` + `release()`，使 `mDanmakuVisible = false`、handler 销毁；重建的 handler 继承该状态，再被 `start()` 清掉消息，弹幕永久不画。
- **改法**：将数据、`prepare`、`start`、时间同步合并进单个 `DisposableEffect`，每次变化都新建干净的 `DanmakuView`，释放时 `removeCallbacks` + `removeView` + `release()`。

### 4. 密集弹幕叠字（`67e25d7d`）

- **根因**：`preventOverlapping()` 文档写明默认允许重叠，且 `setMaximumLines()` 默认不限行数，密集 XML 下直接铺满整屏并同轨追尾。
- **改法**：见「防重叠与密度控制」。

### 5. 防重叠后弹幕过稀

- **根因**：上一轮同时把滚动行数压到 3–8 行，并调用 `setMaximumVisibleSizeInScreen(50)`。DFM 的 `QuantityDanmakuFilter` 并非简单计数，而会在密集段按 `MAX_Duration_Scroll_Danmaku / (maxSize * 1.2)` 计算最小时间间隔，强制跳过滚动弹幕；叠加 `setDanmakuMargin(2dp)` 扩大碰撞判定，观感明显偏稀。
- **改法**：滚动行数放宽到 6–16 行（占可用高度 72%）、顶部/底部固定各 3 行；`setMaximumVisibleSizeInScreen(0)` 关闭数量限流；`setDanmakuMargin(0)`。仍保留 `preventOverlapping` 四种类型全开与重复合并，避免退回叠字。

### 6. 稀疏时仍出现后一条追上前一条（fork 引擎补丁）

- **根因**：并非 XML 数据问题，而是 DFM 的速度模型。所有滚动弹幕共享同一个 `MAX_Duration_Scroll_Danmaku`，而 `R2LDanmaku.measure()` 用 `mStepX = (屏宽 + 弹幕宽) / 共享时长`，导致**长弹幕比短弹幕跑得快**；当后发长弹幕与前发短弹幕同轨时就会中途追上。`DanmakuUtils.willHitInDuration()` 只检查起点与终点两个时刻，漏检中途追尾。
- **改法**：在 fork 的 `R2LDanmaku.measure()` 中统一滚动像素速度 `speed = 屏宽 / 基准时长`，并按该速度给每条弹幕设置独立 `Duration`，保证完整滚出屏幕。同向弹幕相对速度恒为 0，只要入场时不碰撞，之后就不会追尾（`L2RDanmaku` 继承同一 `measure()` 一并受益）。

## 构建与产物

默认只构建 **64 位 arm 手机版 release APK**（正式签名，包名 `dev.jdtech.jellyfin`）：

```bash
gradle :app:phone:assembleLibreRelease -Pandroid.injected.build.abi=arm64-v8a
```

> 产物路径：`app/phone/build/outputs/apk/libre/release/findroid-v1.2.1-libre-arm64-v8a.apk`
> 若输出目录未更新，取 `app/phone/build/intermediates/apk/libre/release/` 下同名文件即可。

代码校验：

```bash
gradle :core:ktfmtCheckMain :core:compileLibreDebugKotlin :app:phone:compileLibreDebugKotlin
```

环境要求、keystore 配置与安装注意事项见 [README.md](README.md#从源码构建)。

## 与自研渲染版对比

| 维度 | `danmu` 自研 Canvas | `poc/danmaku-flame-master`（DFM） |
| ---- | ------------------ | ------------------------------- |
| 渲染实现 | Compose Canvas + `withFrameNanos` | DFM 传统 View + Choreographer / 缓存线程 |
| 事件影响 | 无（纯绘制） | 需原生挂载 `exo_content_frame` 规避 Compose 拦截 |
| 时间同步 | 直接读播放器 `currentPosition` | 写 `DanmakuTimer.videoTime` |
| 防重叠 | 区域分区 + 动态轨道 + 容量满丢弃 | `preventOverlapping` + `setMaximumLines` + 同屏上限 |
| 特效支持 | 滚动 / 顶部 / 底部 | 滚动 / 顶部 / 底部，引擎另支持更多高级模式与变换 |
| 模块体积 | 无额外 native 模块 | 新增 DFM Java 模块（含 JNI 相关类，但当前走文本缓存） |
| 代码可维护性 | 自研逻辑集中在一个文件 | 依赖上游引擎，需适配其状态机与 API 约定 |
| 当前定位 | 功能完整、可直接使用的版本 | 引擎替换可行性验证 |

## 当前状态与后续待办

- 已通过：`:core:ktfmtCheckMain`、双端 Kotlin 编译、手机 arm64-v8a release 打包与签名校验（仅含 `lib/arm64-v8a/`）。
- 已按真机反馈逐项修复：控制栏、弹幕显示、字号、设置后消失、密集叠字、密度过稀。
- 待进一步验证：
  - 极端密集片段下 `scrollLines`（6–16）与防重叠过滤的观感平衡，可按偏好微调；
  - TV 端焦点与遥控器交互（本 PoC 主要面向手机验证）；
  - 高级弹幕模式（如 mode 7）当前统一映射为滚动，未做专门支持；
  - 长时间播放下的内存与缓存线程表现。

若 PoC 综合表现不如自研版，直接切回 `danmu` 分支即可，数据层与设置完全兼容。

## 致谢与许可

- 弹幕引擎：[fengymi/DanmakuFlameMaster](https://github.com/fengymi/DanmakuFlameMaster)（基于 [Bilibili/DanmakuFlameMaster](https://github.com/bilibili/DanmakuFlameMaster)），遵循 Apache-2.0 许可。
- 上游客户端：[jarnedemeulemeester/findroid](https://github.com/jarnedemeulemeester/findroid)
- 弹幕插件：[cxfksword/jellyfin-plugin-danmu](https://github.com/cxfksword/jellyfin-plugin-danmu)
- 本项目沿用上游的 [GPLv3](LICENSE) 许可证。
