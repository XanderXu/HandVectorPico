# Consumer ProGuard rules for the HandVector Pico library.
# These rules are applied to the app that consumes this library.
# Keep the entire public API surface (top-level package + all sub-packages).
-keep class com.handvector.pico.** { public *; }
