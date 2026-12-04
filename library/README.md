# HandVector Pico

[中文版本](./README_CN.md)

A static hand-gesture matching library for **PICO Space Pro** — ported from [HandVector](https://github.com/XanderXu/HandVector) (visionOS / Swift), rewritten in Kotlin on top of the PICO Spatial SDK hand tracking. Other PICO devices are not supported.

It offers two ways to measure a hand:

- **Cosine Similarity**: encodes each finger's bone directions into 27 unit vectors and compares them via dot product. High precision; good for matching built-in or recorded fixed gestures.
- **FingerShape**: parameterizes the hand into per-finger `curl / pinch / spread` scalars (à la Unity XRHands). Intuitive and tunable; good for "how curled is this finger" style interactions.

## Table of Contents

- [Integration](#integration)
- [Quick Start](#quick-start)
- [Core API](#core-api)
  - [Match built-in gestures](#1-match-built-in-gestures)
  - [Record & match custom gestures](#2-record--match-custom-gestures)
  - [FingerShape parameterization](#3-fingershape-parameterization)
  - [Mirror matching (left vs right)](#4-mirror-matching-left-vs-right)
  - [Low-level API](#5-low-level-api)
- [Design Notes](#design-notes)
- [License](#license)

---

## Integration

This library is published via **JitPack**. It targets the PICO Spatial SDK (minSdk 35, PICO Space Pro only).

### 1. Add repositories & dependency

In your `settings.gradle.kts` (or module `build.gradle.kts`) `repositories` block, add JitPack **and** the PICO Spatial SDK repository:

```kotlin
repositories {
    google()
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
    maven { url = uri("https://artifact.bytedance.com/repository/Volcengine") } // PICO Spatial SDK
}
```

Then in your app module's `build.gradle.kts`:

```kotlin
dependencies {
    implementation("com.github.XanderXu:HandVectorPico:<tag>")  // e.g. v1.0.0
}
```

> Replace `<tag>` with a [release tag](https://github.com/XanderXu/HandVectorPico/tags).

### 2. PICO SDK Manager

Your project still needs the PICO SDK Manager configured (set `spatial.tools.dir` in `local.properties`). See the [PICO docs](https://developer-cn.picoxr.com/document/spatial/zh/).

### Alternative: source integration

If you prefer including the sources directly (no JitPack), you can also reference the module locally:

```kotlin
// settings.gradle.kts
include(":library")
project(":library").projectDir = file("path/to/HandVectorPico/library")
// build.gradle.kts
implementation(project(":library"))
```

### 3. Requirements

| Item | Requirement |
|---|---|
| compileSdk / minSdk / targetSdk | 35 |
| ABI | `arm64-v8a` |
| Java / Kotlin | 11 |
| PICO Spatial SDK BOM | 0.13.3 |
| Device | PICO Space Pro only |

> Hand tracking (`HandTrackingProvider`) is annotated `@RequiredFullSpace` and **must run inside an immersive Stage**, not in a 2D window container. See the demo's `HandMatchStage`.

---

## Quick Start

The most common need: take PICO hand-tracking data and score it against the 8 built-in gestures. One call to `computeMatch`:

```kotlin
import com.handvector.pico.BuiltinGestures
import com.handvector.pico.SimilarityMethod
import com.handvector.pico.asTarget
import com.handvector.pico.computeMatch

// 1) Start hand tracking inside a Stage (see demo/HandMatchStage.kt)
val handProvider = HandTrackingProvider()
handProvider.start()
// ... each frame, read HandTrackingData from handProvider.dataFlow

// 2) Load built-in gestures (once)
val builtin = BuiltinGestures.load(context)  // 8 gestures: 👆✌️✋👌✊🤘🤙🫱🏿‍🫲🏻
val targets = builtin.map { it.asTarget() }

// 3) Score each frame
val snapshot = computeMatch(
    data = handTrackingData,
    targets = targets,
    method = SimilarityMethod.COSINE,
    mirror = true,            // lets a right hand match left-stored built-ins
)
// snapshot.left / snapshot.right are each hand's scores
// snapshot.left.scores[0] is the top gesture: key(emoji), label, score∈[0,1], matched
```

---

## Core API

All public API lives under `com.handvector.pico` (one-shot entry points) and `com.handvector.pico.core` (low-level).

### 1. Match built-in gestures

The 8 built-in gestures reuse the original HandVector `BuiltinHand.json`: 👆✌️✋👌✊🤘🤙🫱🏿‍🫲🏻.

```kotlin
val gestures: List<BuiltinGestures.Entry> = BuiltinGestures.load(context)
val targets = gestures.map { it.asTarget() }

val snapshot = computeMatch(data, targets, SimilarityMethod.COSINE, mirror = true)
snapshot.left.scores.forEach { g ->
    println("${g.key} ${g.label}: ${g.score}  matched=${g.matched}")
    // per-finger breakdown:
    g.eachFinger.forEach { (finger, score) -> println("  $finger: $score") }
}
```

### 2. Record & match custom gestures

Convert the current hand to an `HVHandInfo`, then persist as JSON (see the demo's `RecordedGestureStore`):

```kotlin
import com.handvector.pico.adapter.PicoHandAdapter
import com.handvector.pico.core.HVChirality
import com.handvector.pico.core.HVHandJsonModel
import com.handvector.pico.RecordedGesture

// Grab one frame's HandPose
val hand: HVHandInfo? = PicoHandAdapter.toHVHandInfo(handPose, chirality = HVChirality.RIGHT)

// Vision Pro-compatible output is the default: ARKit axes and all 27 joints
val visionJson: String = HVHandJsonModel.fromHandInfo("myGesture", hand!!).toJsonString()

// Save PICO's native 26-joint names, coordinates, and rotations directly from HandPose
val picoJson: String = HVHandJsonModel.fromPicoHandPose(
    name = "myGesture",
    pose = handPose,
    chirality = HVChirality.RIGHT,
).toJsonString()

// Both formats share one import path; File and InputStream are also accepted
val restored: HVHandInfo? = HVHandJsonModel.fromJson(visionJson).toHVHandInfo()
val restoredFromFile: HVHandInfo? = HVHandJsonModel.fromJson(jsonFile).toHVHandInfo()

// Convert a PICO recording to complete 27-joint Vision Pro JSON afterwards
val convertedVisionJson: String? =
    HVHandJsonModel.fromJson(picoJson).toVisionProModel()?.toJsonString()

// Use as a match target
val myTarget = RecordedGesture(key = "★", label = "myGesture", hand = restored!!)
val snapshot = computeMatch(data, listOf(myTarget), SimilarityMethod.COSINE, mirror = false)
```

### 3. FingerShape parameterization

Parameterizes the current hand into 5 fingers' `baseCurl / tipCurl / fullCurl / pinch / spread` (range [0,1]; pinch is null for thumb, spread is null for little finger). **Does not match gestures** — only describes the hand's shape.

```kotlin
import com.handvector.pico.core.HVFingerShape
import com.handvector.pico.core.HVJointOfFinger

val shape = hand.calculateFingerShape(HVJointOfFinger.INDEX_FINGER)
println("fullCurl=${shape.fullCurl} pinch=${shape.pinch} spread=${shape.spread}")

// Or compute all fingers of both hands at once:
val snapshot = computeMatch(data, emptyList(), SimilarityMethod.FINGER_SHAPE, mirror = false)
snapshot.left.fingerShapes.forEach { row ->
    println("${row.finger}: curl=${row.fullCurl} pinch=${row.pinch} spread=${row.spread}")
}
```

### 4. Mirror matching (left vs right)

Built-in gestures are all stored as **left hands**. With mirror mode off, only hands of the same chirality are compared. With `mirror = true`, an opposite-hand pose is compared against the target's `reversedChirality()` version, so a live right hand can match a left-stored gesture.

```kotlin
computeMatch(data, targets, SimilarityMethod.COSINE, mirror = true)
//                                          ↑ enable for right-handed users
```

### 5. Low-level API

If `computeMatch` doesn't fit your needs, use the `core` layer directly:

```kotlin
import com.handvector.pico.core.*

// Convert a PICO HandPose to HVHandInfo (forearm joints PICO lacks are ignored)
val hand: HVHandInfo? = PicoHandAdapter.toHVHandInfo(pose, HVChirality.RIGHT)

// Cosine similarity (defaults to flexibleJointOnly=true: only curling joints)
val score: Float = hand.similarityFiveFingers(otherHand)          // [−1, 1]
val detail = hand.averageAndEachSimilarities(
    HVJointOfFinger.FIVE_FINGERS, otherHand,
)  // (average, eachFinger map)

// World directions (palm normal, fingers-extended, thumb)
val palmDir: Vec3 = hand.palmDirection
val fingersDir: Vec3 = hand.fingersExtendedDirection
```

| Entry | Purpose |
|---|---|
| `computeMatch(...)` | One-shot: hand data → both-hands match snapshot (recommended) |
| `BuiltinGestures.load(ctx)` | Load the 8 built-in gestures |
| `PicoHandAdapter.toHVHandInfo(pose, chirality)` | PICO HandPose → HVHandInfo |
| `HVHandInfo.similarityFiveFingers(other)` | Single-hand cosine match (returns [−1,1]) |
| `HVHandInfo.averageAndEachSimilarities(...)` | Match + per-finger breakdown |
| `HVHandInfo.calculateFingerShape(finger)` | Single-finger FingerShape |
| `HVHandJsonModel.fromHandInfo(...).toJsonString()` | Export Vision Pro-compatible 27-joint JSON |
| `HVHandJsonModel.fromPicoHandPose(...).toJsonString()` | Export native PICO 26-joint JSON |
| `HVHandJsonModel.fromJson(String/File/InputStream)` | Import Vision Pro or PICO JSON |
| `HVHandInfo.palmDirection` etc. | World-direction helpers |

---

## Design Notes

### Forearm joints

The visionOS version gets two forearm joints (`forearmWrist` / `forearmArm`) from ARKit. PICO instead provides 26 joints including `PALM`, but no forearm joints. Runtime loading accepts both Vision Pro's 27-joint set and PICO's native 26-joint set. The default `fiveFingers` match set excludes both forearm and PALM, so both formats produce the same finger matching behavior.

The demo records native PICO JSON by default. `fromPicoHandPose` retains the SDK's 26 native names, world positions, and Z-along-bone rotations; import then rebuilds the ARKit-style matrices required by HandVector matching. The Vision Pro toggle in the JSON viewer calls `toVisionProModel()` and synthesizes `forearmWrist / forearmArm` with the original HandVector `VisionSimHands` construction. Selected shows the 27-joint ARKit JSON; deselected restores the original PICO JSON.

### Joint matrix reconstruction

PICO's joint rotation convention has the **bone along the Z axis**, while the algorithm (especially FingerShape curl) relies on ARKit's **bone along the X axis** convention. Therefore `PicoHandAdapter` **does not use PICO's rotation** — it rebuilds ARKit-style joint matrices purely from joint positions (ported from the original `VisionSimHands.calculateJointTransform`), encoding the left/right mirror so curl/spread come out correct on both hands.

### Score semantics

- Raw cosine similarity is in [−1, 1] (+1 perfect same-hand match, −1 perfect opposite-hand). `computeMatch` displays scores in [0,1], clamping negative values to zero; opposite-hand targets are only compared when mirror mode is enabled.
- The `matched` flag is decided by a threshold (default 0.85), adjustable via `computeMatch`'s `threshold` parameter.

---

## Full Example

The `demo/` module is a complete sample app demonstrating:

- Hand tracking inside an immersive Stage
- Side-by-side live scores for the 8 built-in gestures
- FingerShape mode showing all 5 scalars per finger
- Recording custom gestures + JSON view/copy + persistence
- Mirror matching / threshold slider / skeleton-visibility toggle

Build with `./gradlew :demo:assembleDebug` and install on PICO Space Pro.

---

## License

MIT (same as the original HandVector project).
