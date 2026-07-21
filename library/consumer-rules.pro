# Consumer ProGuard rules for the HandVector Pico library.
# These rules are applied to the app that consumes this library.
# Keep the public API surface.
-keep class com.handvector.pico.core.** { public *; }
-keep class com.handvector.pico.adapter.** { public *; }
