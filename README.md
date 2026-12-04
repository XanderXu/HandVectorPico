# HandVectorPico

[中文版本](./README_CN.md)

A PICO port of [HandVector](https://github.com/XanderXu/HandVector) (visionOS / Swift) — rewritten in Kotlin on top of the PICO Spatial SDK hand tracking for static hand-gesture matching. Device support is limited to **PICO Space Pro**.

## Table of Contents

- [Module Structure](#module-structure)
- [Features](#features)
- [Integration & Usage](#integration--usage)
- [Build & Run](#build--run)
- [Requirements](#requirements)
- [License](#license)

## Module Structure

This project is split into a library + a demo app (two Gradle modules):

| Module | Description |
|---|---|
| [`library/`](./library) | The gesture-matching library (pure algorithm + PICO adapter + one-shot `computeMatch` entry). **[Library docs →](./library/README.md)** |
| [`demo/`](./demo) | Sample app: immersive Stage matching, FingerShape, recording, JSON export |

## Features

`HandVectorPico` offers two ways to measure a hand:

* **Cosine Similarity**: encodes each finger's bone directions into 27 unit vectors and compares them via dot product. High precision, good for matching fixed gestures (built-in or recorded). Pro: accurate; Con: less interpretable.
* **FingerShape**: parameterizes the hand into per-finger `curl / pinch / spread` scalars (à la Unity XRHands). Intuitive and tunable. Pro: easy to understand; Con: lower precision (doesn't fully use joint pose data).

Full feature list:

- Cosine-similarity matching against 8 built-in gestures (👆✌️✋👌✊🤘🤙🫱🏿‍🫲🏻)
- FingerShape parameterization (per-finger curl/pinch/spread)
- Record custom gestures + JSON persistence (native PICO 26-joint output by default, convertible to Vision Pro 27-joint JSON after recording)
- Import and match either Vision Pro 27-joint or native PICO 26-joint JSON
- Dedicated three-column recording/conversion/verification page with live overall and per-finger scores; recordings are excluded from normal matching by default
- Mirror matching (left vs right hand)
- Adjustable match threshold / skeleton-visibility toggle
- Joint visualization (axis-color cubes tracking 25 joints)
- Side-by-side live display of both hands

## Integration & Usage

Full API docs live in **[library/README.md](./library/README.md)**. Minimal usage:

```kotlin
import com.handvector.pico.BuiltinGestures
import com.handvector.pico.SimilarityMethod
import com.handvector.pico.asTarget
import com.handvector.pico.computeMatch

// 1) Load built-in gestures (once)
val targets = BuiltinGestures.load(context).map { it.asTarget() }

// 2) Compute scores each frame (handTrackingData comes from a Stage)
val snapshot = computeMatch(
    data = handTrackingData,
    targets = targets,
    method = SimilarityMethod.COSINE,
    mirror = true,  // enable for right-handed users
)
// snapshot.left / snapshot.right hold each hand's scores
```

## Build & Run

```bash
# First set up the PICO SDK Manager (spatial.tools.dir in local.properties)
# Build and install the demo on PICO Space Pro
./gradlew :demo:assembleDebug
adb install demo/build/outputs/apk/debug/demo-debug.apk
```

> **Note**: PICO hand tracking (`HandTrackingProvider`) is annotated `@RequiredFullSpace` — it **must run inside an immersive Stage**, not in a 2D window container. See the demo's `HandMatchStage`.

## Requirements

| Item | Requirement |
|---|---|
| PICO Spatial SDK BOM | 0.13.3 |
| compileSdk / minSdk / targetSdk | 35 |
| ABI | `arm64-v8a` |
| Java / Kotlin | 11 |
| Device | PICO Space Pro only |

## License

HandVectorPico is released under the MIT license, same as the original [HandVector](https://github.com/XanderXu/HandVector).
