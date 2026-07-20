# 第二阶段：Stage 化手势匹配 + 双相似度方案

## 问题诊断
窗口能显示但手势不匹配——PICO `HandTrackingProvider` 标注了 `@RequiredFullSpace`，**只在 Stage/全空间模式下提供手部数据**，2D 窗口容器里 `dataFlow` 永远是空。必须先 `openStage` 进入沉浸空间才能拿到手。

## 架构方案
分三个协同的 PICO 容器（参考 Remy-Pico 的"窗口 + Stage + 伴随窗口"模式）：

```
DefaultWindowContainer (HomeWindow)
  └─ 主面板：标题 + 「进入沉浸匹配」按钮 + 说明 + 模式/方案选择入口
Stage (HandMatchStage, StageStyle.Mixed)
  └─ SpatialView：HandTrackingProvider + 每帧算分 + 3D 关节小球可视化
WindowContainer (ResultWindow, 伴随窗口)
  └─ 匹配结果面板：8 进度条 + 分指分数 + 手别/方案切换 + 录制按钮
```

**数据流**：Stage 里的 `HandTrackingProvider` 拿到 full-space 手部数据 → `PicoHandAdapter` 转 HVHandInfo → 按当前方案（余弦 / FingerShape）算分 → 结果写共享状态 → ResultWindow（伴随窗口，悬在空间里）实时刷新。Stage 同时用 ECS 实体渲染 21 个关节小球做可视化。

## 文件改动

### 1. 新增 `core/HVFingerShape.kt`（移植第二种方案）
逐行对应 `HVFingerShape.swift`：
- `FingerShapeType` enum（baseCurl/tipCurl/fullCurl/pinch/spread，位标志）
- `HVFingerShape` data class：fullCurl/baseCurl/tipCurl（Float）/pinch/spread（Float?）
- 构造函数：`(finger, joints: Map<HVJointName, HVJointInfo>, types: Set)`
- 用 `joint.transformToParent.basisX`（列主序 column 0 = X 轴）算 `atan2(x, y)/π*180`，线性映射
- pinch = 拇指尖到指尖距离（反转区间）；spread = 相邻指水平夹角
- `FingerShapeConfiguration`：5 指各自的 max/min 常量（照抄 thumb/index/middle/ring/little）
- `nextNeighbourFinger` 扩展（thumb→index...ring→little）
- **新增匹配函数**：`fingerShapeSimilarity(a, b, types)` —— 两手各指参数之差的平均（差越小越像，归一化到 [0,1]：`1 - avg(|a-b|)`）。原库只参数化不匹配，我补一个对比逻辑

### 2. 新增 `ui/MatchState.kt`（共享状态容器）
脱离 Compose 的纯状态类，供 Stage 写、Window 读：
- `MatchSnapshot`：左右手在场标志 + 各手势分数列表 + 分指详情
- `MatchConfig`：当前 `SimilarityMethod`（COSINE / FINGER_SHAPE）+ `ActiveHand`
- 用 `mutableStateOf` 包裹，跨容器订阅

### 3. 改造 `ui/HandMatchStage.kt`（新增，沉浸式 Stage）
- `HandMatchStage` object，`const val Id = "HandMatchStage"`
- `operator fun invoke()`：`SpatialView` 三 lambda
  - `initial`：建关节小球实体池（21 个 `ModelEntity`，UnlitMaterial 绿色）
  - `update`：每帧读 `handTrackingProvider.dataFlow` 最新值 → 转两份 HVHandInfo（左右）→ 按当前方案算 8 个手势分 → 写入共享 `MatchSnapshot`；同时更新小球位置（世界坐标）
  - `attachments`：可选浮层文字
- `DisposableEffect` 管 provider start/stop + lifecycle pause 重建（照 Remy-Pico 的 `key(restartKey)`）

### 4. 改造 `ui/MatchPanel.kt` → 拆成两块
- `HomePanel`（主窗口）：标题 + 进入/退出 Stage 按钮 + 方案说明。不再跑手部追踪
- `ResultPanel`（伴随窗口）：原 8 进度条 UI + 新增**方案切换 Tab**（余弦 / FingerShape）+ 分指详情展开

### 5. 改造 `ui/HandVectorApp.kt`（mainApp）
```kotlin
fun mainApp(scope) = with(scope) {
    DefaultWindowContainer { PicoTheme { HomePanel() } }       // 入口
    Stage(HandMatchStage.Id) { HandMatchStage() }              // 沉浸匹配
    WindowContainer(ResultWindow.Id, Form.Planar, ...) {
        PicoTheme { ResultPanel() }                            // 结果伴随窗
    }
}
```

### 6. 改造 `ui/HandMatchViewModel.kt`
- 手部追踪 + 算分逻辑从 Composable 抽到普通函数 `computeMatch(data, gestures, config)`
- 支持两种方案分支
- ResultPanel 通过共享状态订阅

### 7. Manifest 改动
ResultWindow 需要一个 windowcontainer meta-data 块（或代码里 `openWindowContainer`）。现有 HomeWindow meta-data 保留。

## 关键注意点
1. **手部数据来源**：必须在 Stage 的 `SpatialView` 内 `start()` provider，不在窗口容器。@RequiredFullSpace。
2. **伴随窗口生命周期**：Stage 关闭时同步 `closeWindowContainer(ResultWindow.Id)`（照 Remy-Pico `closeCompanionWindows`）。
3. **Stage 暂停/恢复**：照 Remy-Pico 用 `key(restartKey)` 整个重建 SpatialView，否则恢复后黑屏。
4. **两种方案的分数语义统一到 [0,1]**：余弦用 `|score|`；FingerShape 用 `1 - avg|Δ|`。这样 UI 进度条复用。
5. **FingerShape 不支持 metacarpal/forearm**：方案切换时手势集合不变（都基于五指），但 FingerShape 对拇指无 pinch、对小指无 spread——匹配时只比都有的参数。
6. **录制手势**：在 Stage 里抓快照（provider.latestData），转成 HVHandInfo 存 JSON；两种方案都能用录制的手势。
7. **关节小球可视化**：用世界坐标 `joint.position` 直接定位，每帧 `setPosition`；无手势时隐藏。

## 工作步骤
1. 写 `core/HVFingerShape.kt` + 单测（验证 curl 角度计算、自比相似度=1）
2. 写 `ui/MatchState.kt` 共享状态
3. 写 `ui/HandMatchStage.kt`（SpatialView + 手部追踪 + 算分 + 关节可视化）
4. 改 `ui/MatchPanel.kt` → HomePanel + ResultPanel（加方案 Tab）
5. 改 `ui/HandVectorApp.kt` mainApp（注册 Stage + ResultWindow）
6. 改 `ui/HandMatchViewModel.kt`（双方案 computeMatch）
7. Manifest 加 ResultWindow meta-data（如需）
8. `gradlew assembleDebug` + 单测验证

## 不在本阶段范围
- Stage 内 3D 手势"教学"模型（显示目标手势的骨架）；当前只可视化实时手
- 真机阈值标定（两种方案阈值可能不同，留待真机调）

## 需要的权限
- Bash：运行 gradlew 编译和单测