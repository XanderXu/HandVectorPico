package com.handvector.pico.platform

import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

/**
 * Minimal launch activity. PICO's [SpatialLaunchActivity] drives the spatial
 * window-container/stage lifecycle; this class just needs to exist and be the
 * LAUNCHER entry declared in AndroidManifest.xml. All UI is declared declaratively
 * in [com.handvector.pico.ui.mainApp].
 */
class LaunchActivity : SpatialLaunchActivity()
