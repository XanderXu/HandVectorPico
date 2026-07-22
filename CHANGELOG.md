# Changelog

All notable changes to this project are documented here.
The format is based on [Keep a Changelog](https://keepachangelog.com/), and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [1.0.0] - 2026-07

Initial release — a PICO port of [HandVector](https://github.com/XanderXu/HandVector) (visionOS), ported to Kotlin on the PICO Spatial SDK.

### Added
- **Cosine similarity matching**: 27 bone-direction vectors per hand, match against 8 built-in gestures (👆✌️✋👌✊🤘🤙🫱🏿‍🫲🏻) or user-recorded gestures. Per-finger score breakdown.
- **FingerShape parameterization**: per-finger `baseCurl / tipCurl / fullCurl / pinch / spread` scalars (Unity XRHands style), with calibration constants ported from the original.
- **PICO hand adapter** (`PicoHandAdapter`): converts PICO `HandPose` → `HVHandInfo`, rebuilding ARKit-style joint matrices from positions (ignores PICO rotation whose bone axis differs) and handling left/right chirality.
- **Mirror matching**: compare against the chirality-flipped target and keep the higher score, so a right hand matches left-stored built-in gestures.
- **One-shot `computeMatch` API**: hand tracking data → both-hands match snapshot (cosine or FingerShape).
- **JSON persistence**: serialize/deserialize gestures (`BuiltinHand.json` schema, tolerant of trailing commas); recorded gestures persist across app restarts.
- **World-direction helpers**: `palmDirection`, `fingersExtendedDirection`, `thumbExtendedDirection`, `fingerPositionDirection`.
- **Library + Demo split**: `library` module (publishable AAR via JitPack) + `demo` app.
- **Demo app**: immersive Stage hand tracking, side-by-side live scores, FingerShape view, recording + JSON view/copy, adjustable threshold, skeleton-visibility toggle, axis-color cube joint visualization.

### Notes
- Forearm joints (forearmWrist / forearmArm) are ignored — PICO hand tracking provides no forearm data; matching uses the 25 available joints.
- minSdk 35 (PICO Spatial SDK requirement); targets PICO 4 Ultra-class devices.
