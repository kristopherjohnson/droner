package net.kristopherjohnson.droner

import kotlinx.coroutines.Dispatchers
import net.kristopherjohnson.droner.audio.AtomicDroneParameters
import net.kristopherjohnson.droner.audio.DroneAudioBackend
import net.kristopherjohnson.droner.audio.DroneAudioEngine
import net.kristopherjohnson.droner.model.DroneState
import net.kristopherjohnson.droner.model.DroneStateStore
import net.kristopherjohnson.droner.model.MusicalPitch
import net.kristopherjohnson.droner.model.NoteName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DroneStatePersistenceTest {

    private class InMemoryStateStore : DroneStateStore {
        private var stored: DroneState? = null
        override fun load(): DroneState? = stored?.clamped()
        override fun save(state: DroneState, synchronous: Boolean) {
            stored = state.clamped()
        }
        override fun clear() {
            stored = null
        }
    }

    private class NoOpAudioBackend : DroneAudioBackend {
        var startCount = 0
        var stopCount = 0
        override fun startAudio(parameters: AtomicDroneParameters, initialState: DroneState): String? {
            startCount++
            return null
        }
        override fun stopAudio() {
            stopCount++
        }
        override fun updateNotification(pitch: MusicalPitch) = Unit
    }

    @Test
    fun storeRoundTripsAllControls() {
        val store = InMemoryStateStore()
        assertNull(store.load())

        val saved = DroneState(
            note = NoteName.F_SHARP,
            octave = 1,
            volume = 0.42,
            lowPassNormalized = 0.31,
            reverbLevel = 0.85,
            chorusLevel = 0.62,
            chorusSpeedNormalized = 0.18
        )
        store.save(saved, synchronous = true)

        assertEquals(saved, store.load())
    }

    @Test
    fun stateClampsOutOfRangeValues() {
        val invalid = DroneState(
            note = NoteName.A,
            octave = 99,
            volume = 2.5,
            lowPassNormalized = -0.4,
            reverbLevel = 1.7,
            chorusLevel = -1.0,
            chorusSpeedNormalized = 4.0
        ).clamped()

        assertEquals(MusicalPitch.VALID_OCTAVES.last, invalid.octave)
        assertEquals(1.0, invalid.volume, 0.0)
        assertEquals(0.0, invalid.lowPassNormalized, 0.0)
        assertEquals(1.0, invalid.reverbLevel, 0.0)
        assertEquals(0.0, invalid.chorusLevel, 0.0)
        assertEquals(1.0, invalid.chorusSpeedNormalized, 0.0)
    }

    @Test
    fun engineSavesAndRestoresStateAcrossRelaunch() {
        val store = InMemoryStateStore()
        val backend1 = NoOpAudioBackend()
        val firstEngine = DroneAudioEngine(
            stateStore = store,
            backend = backend1,
            dispatcher = Dispatchers.Unconfined
        )

        firstEngine.setNote(NoteName.D_SHARP)
        firstEngine.setOctave(1)
        firstEngine.setVolume(0.63)
        firstEngine.setLowPassNormalized(0.44)
        firstEngine.setReverbLevel(0.72)
        firstEngine.setChorusLevel(0.51)
        firstEngine.setChorusSpeedNormalized(0.27)
        firstEngine.saveStateSync()
        firstEngine.shutdown()

        val backend2 = NoOpAudioBackend()
        val relaunched = DroneAudioEngine(
            stateStore = store,
            backend = backend2,
            dispatcher = Dispatchers.Unconfined
        )
        val state = relaunched.uiState.value
        assertEquals(NoteName.D_SHARP, state.note)
        assertEquals(1, state.octave)
        assertEquals(0.63, state.volume, 1e-6)
        assertEquals(0.44, state.lowPassNormalized, 1e-6)
        assertEquals(0.72, state.reverbLevel, 1e-6)
        assertEquals(0.51, state.chorusLevel, 1e-6)
        assertEquals(0.27, state.chorusSpeedNormalized, 1e-6)
        assertFalse(state.isPlayingTarget)
        relaunched.shutdown()
    }
}
