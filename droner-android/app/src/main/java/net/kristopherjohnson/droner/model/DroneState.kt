package net.kristopherjohnson.droner.model

import android.content.Context
import android.content.SharedPreferences
import net.kristopherjohnson.droner.audio.ParameterMapping

/** Serializable snapshot of all 7 user-adjustable drone controls. */
data class DroneState(
    val note: NoteName,
    val octave: Int,
    val volume: Double,
    val lowPassNormalized: Double,
    val reverbLevel: Double,
    val chorusLevel: Double,
    val chorusSpeedNormalized: Double
) {
    /** Returns a copy with all numeric fields clamped to valid bounds. */
    fun clamped(): DroneState = DroneState(
        note = note,
        octave = octave.coerceIn(MusicalPitch.VALID_OCTAVES),
        volume = volume.coerceIn(0.0, 1.0),
        lowPassNormalized = lowPassNormalized.coerceIn(0.0, 1.0),
        reverbLevel = reverbLevel.coerceIn(0.0, 1.0),
        chorusLevel = chorusLevel.coerceIn(0.0, 1.0),
        chorusSpeedNormalized = chorusSpeedNormalized.coerceIn(0.0, 1.0)
    )

    companion object {
        val DEFAULT = DroneState(
            note = NoteName.C,
            octave = 2,
            volume = 0.75,
            lowPassNormalized = ParameterMapping.cutoffHzToNormalized(3200.0),
            reverbLevel = 0.45,
            chorusLevel = 0.35,
            chorusSpeedNormalized = ParameterMapping.chorusSpeedHzToNormalized(0.35)
        )
    }
}

/** Abstraction for persisting and restoring [DroneState]. */
interface DroneStateStore {
    fun load(): DroneState?
    fun save(state: DroneState, synchronous: Boolean = false)
    fun clear()
}

/** Persists [DroneState] into [SharedPreferences]. */
class SharedPreferencesDroneStateStore(
    private val prefs: SharedPreferences
) : DroneStateStore {

    constructor(context: Context) : this(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    override fun load(): DroneState? {
        if (!prefs.getBoolean(KEY_HAS_STATE, false)) return null
        val note = NoteName.fromSemitone(prefs.getInt(KEY_NOTE, DroneState.DEFAULT.note.semitone))
        val octave = prefs.getInt(KEY_OCTAVE, DroneState.DEFAULT.octave)
        val volume = prefs.getFloat(KEY_VOLUME, DroneState.DEFAULT.volume.toFloat()).toDouble()
        val lowPass = prefs.getFloat(KEY_LOW_PASS, DroneState.DEFAULT.lowPassNormalized.toFloat()).toDouble()
        val reverb = prefs.getFloat(KEY_REVERB, DroneState.DEFAULT.reverbLevel.toFloat()).toDouble()
        val chorusLevel = prefs.getFloat(KEY_CHORUS_LEVEL, DroneState.DEFAULT.chorusLevel.toFloat()).toDouble()
        val chorusSpeed = prefs.getFloat(KEY_CHORUS_SPEED, DroneState.DEFAULT.chorusSpeedNormalized.toFloat()).toDouble()
        return DroneState(
            note = note,
            octave = octave,
            volume = volume,
            lowPassNormalized = lowPass,
            reverbLevel = reverb,
            chorusLevel = chorusLevel,
            chorusSpeedNormalized = chorusSpeed
        ).clamped()
    }

    override fun save(state: DroneState, synchronous: Boolean) {
        val sanitized = state.clamped()
        val editor = prefs.edit()
            .putBoolean(KEY_HAS_STATE, true)
            .putInt(KEY_NOTE, sanitized.note.semitone)
            .putInt(KEY_OCTAVE, sanitized.octave)
            .putFloat(KEY_VOLUME, sanitized.volume.toFloat())
            .putFloat(KEY_LOW_PASS, sanitized.lowPassNormalized.toFloat())
            .putFloat(KEY_REVERB, sanitized.reverbLevel.toFloat())
            .putFloat(KEY_CHORUS_LEVEL, sanitized.chorusLevel.toFloat())
            .putFloat(KEY_CHORUS_SPEED, sanitized.chorusSpeedNormalized.toFloat())
        if (synchronous) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val PREFS_NAME = "net.kristopherjohnson.droner.savedState.v1"
        private const val KEY_HAS_STATE = "has_state"
        private const val KEY_NOTE = "note"
        private const val KEY_OCTAVE = "octave"
        private const val KEY_VOLUME = "volume"
        private const val KEY_LOW_PASS = "low_pass_normalized"
        private const val KEY_REVERB = "reverb_level"
        private const val KEY_CHORUS_LEVEL = "chorus_level"
        private const val KEY_CHORUS_SPEED = "chorus_speed_normalized"
    }
}
