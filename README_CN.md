# HandVectorPico

[English](./README.md)

[HandVector](https://github.com/XanderXu/HandVector)（visionOS / Swift）的 PICO 移植版 —— 用 Kotlin 重写，对接 PICO Spatial SDK 的手部追踪，提供静态手势匹配，**仅支持 PICO Space Pro** 设备。

## 目录

- [模块结构](#模块结构)
- [功能](#功能)
- [集成与用法](#集成与用法)
- [编译运行](#编译运行)
- [环境要求](#环境要求)
- [License](#license)

## 模块结构

本项目拆分为「库 + 示例应用」两个 Gradle 模块：

| 模块 | 说明 |
|---|---|
| [`library/`](./library) | 手势匹配库（纯算法 + PICO 适配器 + 一站式 `computeMatch` 入口）。**[库用法文档 →](./library/README_CN.md)** |
| [`demo/`](./demo) | 示例应用：沉浸式 Stage 手势匹配、FingerShape、录制、JSON 导出 |

## 功能

`HandVectorPico` 提供两种手势度量方案：

* **余弦相似度（Cosine Similarity）**：把每根手指的骨头方向编码为 27 个单位向量，比较两手的向量点积。精度高，支持匹配内置/录制的固定手势。优点：精度高；缺点：可解释性差。
* **FingerShape**：把手参数化为每根手指的 `curl / pinch / spread` 标量（参考 Unity XRHands），直观、可调。优点：数值易懂；缺点：未充分利用关节位姿信息，精度略低。

完整功能列表：

- 余弦相似度匹配 8 个内置手势（👆✌️✋👌✊🤘🤙🫱🏿‍🫲🏻）
- FingerShape 手指参数化（每指 curl/pinch/spread）
- 录制自定义手势 + JSON 持久化（默认 PICO 原生 26 关节，录制后可转换为 Vision Pro 27 关节）
- 导入并匹配 Vision Pro 27 关节 / PICO 原生 26 关节 JSON
- 独立的录制/转换/检验页面；录制页采用左右手评分 + 中央控制的三栏结构，并显示总体及五指实时匹配度，录制手势默认不加入主匹配结果
- 镜像匹配（左右手互比）
- 匹配阈值调节 / 骨架可视化开关
- 关节可视化（六色立方体实时跟随 25 个关节）
- 双手并排实时显示

## 集成与用法

库的完整 API 文档见 **[library/README_CN.md](./library/README_CN.md)**。最简用法：

```kotlin
import com.handvector.pico.BuiltinGestures
import com.handvector.pico.SimilarityMethod
import com.handvector.pico.asTarget
import com.handvector.pico.computeMatch

// 1) 加载内置手势（只需一次）
val targets = BuiltinGestures.load(context).map { it.asTarget() }

// 2) 每帧算分（在 Stage 里拿到 handTrackingData）
val snapshot = computeMatch(
    data = handTrackingData,
    targets = targets,
    method = SimilarityMethod.COSINE,
    mirror = true,  // 右手用户务必开镜像
)
// snapshot.left / snapshot.right 是双手各自的分数
```

## 编译运行

```bash
# 需先配置 PICO SDK Manager（local.properties 设 spatial.tools.dir）
# 在 PICO Space Pro 上安装并运行示例
./gradlew :demo:assembleDebug
adb install demo/build/outputs/apk/debug/demo-debug.apk
```

> **注意**：PICO 手部追踪（`HandTrackingProvider`）标注了 `@RequiredFullSpace`，**必须在沉浸空间（Stage）中运行**，2D 窗口容器里拿不到数据。参考 demo 的 `HandMatchStage`。

## 环境要求

| 项 | 要求 |
|---|---|
| PICO Spatial SDK BOM | 0.13.3 |
| compileSdk / minSdk / targetSdk | 35 |
| ABI | `arm64-v8a` |
| Java / Kotlin | 11 |
| 设备 | 仅支持 PICO Space Pro |

## License

HandVectorPico 在 MIT license 下发布，与原 [HandVector](https://github.com/XanderXu/HandVector) 项目一致。
