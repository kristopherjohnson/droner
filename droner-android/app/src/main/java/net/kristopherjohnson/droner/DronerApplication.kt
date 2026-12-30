package net.kristopherjohnson.droner

import android.app.Application
import net.kristopherjohnson.droner.audio.AndroidAudioTrackBackend
import net.kristopherjohnson.droner.audio.DroneAudioEngine
import net.kristopherjohnson.droner.model.SharedPreferencesDroneStateStore

class DronerApplication : Application() {
    lateinit var droneEngine: DroneAudioEngine
        private set

    override fun onCreate() {
        super.onCreate()
        val store = SharedPreferencesDroneStateStore(this)
        val backend = AndroidAudioTrackBackend(
            context = this,
            onAudioFocusLostPermanently = { droneEngine.stop() }
        )
        droneEngine = DroneAudioEngine(
            stateStore = store,
            backend = backend
        )
    }
}
