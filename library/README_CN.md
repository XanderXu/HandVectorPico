# HandVector Pico

[English](./README.md)

**仅支持 PICO Space Pro** 的静态手势匹配库 —— 移植自 [HandVector](https://github.com/XanderXu/HandVector)（visionOS / Swift），用 Kotlin 重写，对接 PICO Spatial SDK 的手部追踪。其他 PICO 设备不在支持范围内。

提供两种手势度量方案：

- **余弦相似度（Cosine Similarity）**：把每根手指的骨头方向编码为 27 个单位向量，比较两手的向量点积。精度高，支持匹配内置/录制的固定手势。
- **FingerShape**：把手参数化为每根手指的 `curl / pinch / spread` 标量（参考 Unity XRHands），直观、可调，适合做"手指弯曲度"类交互。

## 目录

- [集成](#集成)
- [快速开始](#快速开始)
- [核心 API](#核心-api)
  - [匹配内置手势](#1-匹配内置手势)
  - [录制并匹配自定义手势](#2-录制并匹配自定义手势)
  - [FingerShape 手指参数化](#3-fingershape-手指参数化)
  - [镜像匹配（左右手互比）](#4-镜像匹配左右手互比)
  - [低层 API](#5-低层-api)
- [设计说明](#设计说明)
- [License](#license)

---

## 集成

本库通过 **JitPack** 发布，目标 PICO Spatial SDK（minSdk 35，仅支持 PICO Space Pro）。

### 1. 添加仓库与依赖

在 `settings.gradle.kts`（或模块 `build.gradle.kts`）的 `repositories` 里加 JitPack **和** PICO Spatial SDK 仓库：

```kotlin
repositories {
    google()
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
    maven { url = uri("https://artifact.bytedance.com/repository/Volcengine") } // PICO Spatial SDK
}
```

然后在 app 模块的 `build.gradle.kts`：

```kotlin
dependencies {
    implementation("com.github.XanderXu:HandVectorPico:<tag>")  // 如 v1.0.0
}
```

> `<tag>` 替换为[发布标签](https://github.com/XanderXu/HandVectorPico/tags)。

### 2. PICO SDK Manager

你的工程仍需配置 PICO SDK Manager（`local.properties` 里设 `spatial.tools.dir`），详见 [PICO 官方文档](https://developer-cn.picoxr.com/document/spatial/zh/)。

### 备选：源码集成

如果不想用 JitPack，也可直接引入模块源码：

```kotlin
// settings.gradle.kts
include(":library")
project(":library").projectDir = file("path/to/HandVectorPico/library")
// build.gradle.kts
implementation(project(":library"))
```

库本身已声明 PICO Spatial SDK 依赖（`com.pico.spatial:bom:0.13.3` 等），会传递给你的 app。你的工程仍需配置 PICO SDK Manager（`local.properties` 里设 `spatial.tools.dir`），详见 [PICO 官方文档](https://developer-cn.picoxr.com/document/spatial/zh/)。

### 3. 环境要求

| 项 | 要求 |
|---|---|
| compileSdk / minSdk / targetSdk | 35 |
| ABI | `arm64-v8a` |
| Java / Kotlin | 11 |
| PICO Spatial SDK BOM | 0.13.3 |
| 设备 | 仅支持 PICO Space Pro |

> 手部追踪（`HandTrackingProvider`）标注了 `@RequiredFullSpace`，**必须在沉浸空间（Stage）中运行**，2D 窗口容器里拿不到数据。参考 demo 的 `HandMatchStage`。

---

## 快速开始

最常见的需求：拿到 PICO 手部追踪数据，算出和 8 个内置手势的相似度。只需一行 `computeMatch`：

```kotlin
import com.handvector.pico.BuiltinGestures
import com.handvector.pico.SimilarityMethod
import com.handvector.pico.asTarget
import com.handvector.pico.computeMatch

// 1) 在 Stage 里启动手部追踪（参考 demo/HandMatchStage.kt）
val handProvider = HandTrackingProvider()
handProvider.start()
// ... 每帧从 handProvider.dataFlow 拿 HandTrackingData

// 2) 加载内置手势（只需一次）
val builtin = BuiltinGestures.load(context)  // 8 个手势：👆✌️✋👌✊🤘🤙🫱🏿‍🫲🏻
val targets = builtin.map { it.asTarget() }

// 3) 每帧算分
val snapshot = computeMatch(
    data = handTrackingData,
    targets = targets,
    method = SimilarityMethod.COSINE,
    mirror = true,            // 让右手能匹配左手存储的内置手势
)
// snapshot.left / snapshot.right 是双手各自的分数
// snapshot.left.scores[0] 是最高分手势：key(emoji)、label、score∈[0,1]、matched
```

---

## 核心 API

所有公开 API 在 `com.handvector.pico` 包下（一站式入口）和 `com.handvector.pico.core` 包下（底层）。

### 1. 匹配内置手势

8 个内置手势直接复用原 HandVector 的 `BuiltinHand.json`：👆✌️✋👌✊🤘🤙🫱🏿‍🫲🏻。

```kotlin
val gestures: List<BuiltinGestures.Entry> = BuiltinGestures.load(context)
val targets = gestures.map { it.asTarget() }

val snapshot = computeMatch(data, targets, SimilarityMethod.COSINE, mirror = true)
snapshot.left.scores.forEach { g ->
    println("${g.key} ${g.label}: ${g.score}  matched=${g.matched}")
    // 想看每根手指的分数：
    g.eachFinger.forEach { (finger, score) -> println("  $finger: $score") }
}
```

### 2. 录制并匹配自定义手势

把当前手转成 `HVHandInfo`，再用 JSON 持久化（参考 demo 的 `RecordedGestureStore`）：

```kotlin
import com.handvector.pico.adapter.PicoHandAdapter
import com.handvector.pico.core.HVChirality
import com.handvector.pico.core.HVHandJsonModel
import com.handvector.pico.RecordedGesture

// 拿到某一帧的 HandPose
val hand: HVHandInfo? = PicoHandAdapter.toHVHandInfo(handPose, chirality = HVChirality.RIGHT)

// 默认生成 Vision Pro 兼容 JSON：ARKit 朝向并补齐 27 个关节
val visionJson: String = HVHandJsonModel.fromHandInfo("myGesture", hand!!).toJsonString()

// 如需 PICO JSON，直接保存 HandPose 的原生 26 关节、命名和坐标朝向
val picoJson: String = HVHandJsonModel.fromPicoHandPose(
    name = "myGesture",
    pose = handPose,
    chirality = HVChirality.RIGHT,
).toJsonString()

// 两种格式使用同一导入入口；也可直接传入 File 或 InputStream
val restored: HVHandInfo? = HVHandJsonModel.fromJson(visionJson).toHVHandInfo()
val restoredFromFile: HVHandInfo? = HVHandJsonModel.fromJson(jsonFile).toHVHandInfo()

// PICO JSON 可在录制后转换为完整的 Vision Pro 27 关节 JSON
val convertedVisionJson: String? =
    HVHandJsonModel.fromJson(picoJson).toVisionProModel()?.toJsonString()

// 作为匹配目标
val myTarget = RecordedGesture(key = "★", label = "myGesture", hand = restored!!)
val snapshot = computeMatch(data, listOf(myTarget), SimilarityMethod.COSINE, mirror = false)
```

### 3. FingerShape 手指参数化

把当前手参数化为 5 根手指各自的 `baseCurl / tipCurl / fullCurl / pinch / spread`（范围 [0,1]，pinch 对拇指为 null、spread 对小指为 null）。**不做手势匹配**，只描述手指形状本身。

```kotlin
import com.handvector.pico.core.HVFingerShape
import com.handvector.pico.core.HVJointOfFinger

val shape = hand.calculateFingerShape(HVJointOfFinger.INDEX_FINGER)
println("fullCurl=${shape.fullCurl} pinch=${shape.pinch} spread=${shape.spread}")

// 或者用 computeMatch 一次算双手所有手指：
val snapshot = computeMatch(data, emptyList(), SimilarityMethod.FINGER_SHAPE, mirror = false)
snapshot.left.fingerShapes.forEach { row ->
    println("${row.finger}: curl=${row.fullCurl} pinch=${row.pinch} spread=${row.spread}")
}
```

### 4. 镜像匹配（左右手互比）

内置手势都是按**左手**存储的。关闭镜像时只匹配同侧手；开启 `mirror = true` 后，异侧手会和目标的 `reversedChirality()` 版本比较，因此右手也能匹配左手存储的手势。

```kotlin
computeMatch(data, targets, SimilarityMethod.COSINE, mirror = true)
//                                          ↑ 右手用户务必开镜像
```

### 5. 低层 API

如果 `computeMatch` 不满足需求，可直接使用 `core` 层：

```kotlin
import com.handvector.pico.core.*

// 把 PICO HandPose 转成 HVHandInfo（库内部已忽略 PICO 没有的手臂关节）
val hand: HVHandInfo? = PicoHandAdapter.toHVHandInfo(pose, HVChirality.RIGHT)

// 余弦相似度（默认只比可弯曲关节 flexibleJointOnly=true）
val score: Float = hand.similarityFiveFingers(otherHand)          // [−1, 1]
val detail = hand.averageAndEachSimilarities(
    HVJointOfFinger.FIVE_FINGERS, otherHand,
)  // (average, eachFinger map)

// 世界方向（掌心法线、手指延伸方向、拇指方向）
val palmDir: Vec3 = hand.palmDirection
val fingersDir: Vec3 = hand.fingersExtendedDirection
```

| 入口 | 用途 |
|---|---|
| `computeMatch(...)` | 一站式：手部数据 → 双手匹配快照（推荐） |
| `BuiltinGestures.load(ctx)` | 加载 8 个内置手势 |
| `PicoHandAdapter.toHVHandInfo(pose, chirality)` | PICO HandPose → HVHandInfo |
| `HVHandInfo.similarityFiveFingers(other)` | 单手余弦匹配（返回 [−1,1]） |
| `HVHandInfo.averageAndEachSimilarities(...)` | 匹配 + 分指明细 |
| `HVHandInfo.calculateFingerShape(finger)` | 单指 FingerShape 参数化 |
| `HVHandJsonModel.fromHandInfo(...).toJsonString()` | 默认导出 Vision Pro 27 关节 JSON |
| `HVHandJsonModel.fromPicoHandPose(...).toJsonString()` | 导出 PICO 原生 26 关节 JSON |
| `HVHandJsonModel.fromJson(String/File/InputStream)` | 导入 Vision Pro 或 PICO JSON |
| `HVHandInfo.palmDirection` 等 | 世界方向辅助 |

---

## 设计说明

### 手臂关节（forearm）

visionOS 版通过 ARKit 提供前臂两个关节（forearmWrist / forearmArm）。PICO 则提供包含 `PALM` 的 26 关节，但没有这两个前臂关节。运行时和导入器同时接受 Vision Pro 27 关节与 PICO 原生 26 关节；默认匹配集合 `fiveFingers` 不含手臂和 PALM，所以两种格式的匹配行为一致。

Demo 录制默认保存 PICO 格式，通过 `fromPicoHandPose` 保留 SDK 的 26 个原生关节名称、世界位置与 Z 轴沿骨骼的原生旋转；导入时再重建 HandVector 匹配所需的 ARKit 风格矩阵。JSON 查看页中的 Vision Pro 开关会调用 `toVisionProModel()`，按原 HandVector `VisionSimHands` 算法补齐 `forearmWrist / forearmArm`；选中时显示 27 关节 ARKit JSON，取消时恢复原始 PICO JSON。

### 关节矩阵重建

PICO 的关节旋转约定是**骨头沿 Z 轴**，而算法（尤其 FingerShape 的 curl）依赖 ARKit 的**骨头沿 X 轴**约定。因此 `PicoHandAdapter` **不使用 PICO 的 rotation**，而是完全用关节位置重建 ARKit 风格的关节矩阵（移植自原版的 `VisionSimHands.calculateJointTransform`），同时编码左右手镜像，保证 curl/spread 在双手上都正确。

### 分数语义

- 余弦相似度原始范围 [−1, 1]（+1 完全匹配同手，−1 完全匹配反手）。`computeMatch` 的显示分数范围为 [0,1]：负分按 0 处理；异侧手仅在启用镜像后参与匹配。
- `matched` 标志由阈值决定，默认 0.85，可通过 `computeMatch` 的 `threshold` 参数调整。

---

## 完整示例

`demo/` 模块是一个完整的示例应用，演示：

- 沉浸式 Stage 里跑手部追踪
- 双手并排显示 8 个内置手势的实时匹配分数
- FingerShape 模式显示每指 5 个参数
- 录制自定义手势 + JSON 查看/复制 + 持久化
- 镜像匹配 / 阈值调节 / 骨架可视化开关

直接 `./gradlew :demo:assembleDebug` 编译，安装到 PICO Space Pro 运行。

---

## License

MIT（与原 HandVector 项目一致）。
