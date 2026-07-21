package com.handvector.pico.platform

import android.app.Application
import com.handvector.pico.ui.mainApp
import com.pico.spatial.ui.foundation.dsl.launch

/**
 * App entry point. PICO Spatial SDK is bootstrapped here: [launch] takes the
 * top-level [com.pico.spatial.ui.foundation.dsl.SpatialAppScope] lambda (declared
 * in [mainApp]) and starts the spatial runtime that renders window containers and
 * stages to the headset.
 */
class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
