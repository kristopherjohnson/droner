package net.kristopherjohnson.droner.audio

import net.kristopherjohnson.droner.model.MusicalPitch
import net.kristopherjohnson.droner.model.NoteName
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ln
import kotlin.math.pow

/**
 * Lock-free parameter bridge between the UI thread and the real-time audio render thread.
 * Uses hardware atomics storing IEEE-754 Float bit patterns so the audio thread never blocks.
 */
class AtomicDroneParameters {
    private val playing = AtomicBoolean(false)
    private val frequencyBits = AtomicInteger(MusicalPitch(NoteName.C, 2).frequencyHz.toFloat().toRawBits())
    private val volumeBits = AtomicInteger(0.75f.toRawBits())
    private val lowPassCutoffBits = AtomicInteger(3200.0f.toRawBits())
    private val reverbLevelBits = AtomicInteger(0.45f.toRawBits())
    private val chorusLevelBits = AtomicInteger(0.35f.toRawBits())
    private val chorusSpeedBits = AtomicInteger(0.35f.toRawBits())
    private val currentEnvelopeBits = AtomicInteger(0.0f.toRawBits())

    var isPlaying: Boolean
        get() = playing.get()
        set(value) = playing.set(value)

    var frequencyHz: Float
        get() = Float.fromBits(frequencyBits.get())
        set(value) = frequencyBits.set(value.toRawBits())

    var volume: Float
        get() = Float.fromBits(volumeBits.get())
        set(value) = volumeBits.set(value.toRawBits())

    var lowPassCutoffHz: Float
        get() = Float.fromBits(lowPassCutoffBits.get())
        set(value) = lowPassCutoffBits.set(value.toRawBits())

    var reverbLevel: Float
        get() = Float.fromBits(reverbLevelBits.get())
        set(value) = reverbLevelBits.set(value.toRawBits())

    var chorusLevel: Float
        get() = Float.fromBits(chorusLevelBits.get())
        set(value) = chorusLevelBits.set(value.toRawBits())

    var chorusSpeedHz: Float
        get() = Float.fromBits(chorusSpeedBits.get())
        set(value) = chorusSpeedBits.set(value.toRawBits())

    /** Current amplitude envelope (0.0..1.0) published by the audio thread for UI feedback. */
    var currentEnvelope: Float
        get() = Float.fromBits(currentEnvelopeBits.get())
        set(value) = currentEnvelopeBits.set(value.toRawBits())
}

/** Logarithmic parameter mapping helpers for musical filter and LFO controls. */
object ParameterMapping {
    const val MIN_CUTOFF_HZ = 80.0
    const val MAX_CUTOFF_HZ = 12_000.0

    const val MIN_CHORUS_SPEED_HZ = 0.05
    const val MAX_CHORUS_SPEED_HZ = 3.0

    fun normalizedToCutoffHz(normalized: Double): Double {
        val clamped = normalized.coerceIn(0.0, 1.0)
        return MIN_CUTOFF_HZ * (MAX_CUTOFF_HZ / MIN_CUTOFF_HZ).pow(clamped)
    }

    fun cutoffHzToNormalized(hz: Double): Double {
        val clamped = hz.coerceIn(MIN_CUTOFF_HZ, MAX_CUTOFF_HZ)
        return ln(clamped / MIN_CUTOFF_HZ) / ln(MAX_CUTOFF_HZ / MIN_CUTOFF_HZ)
    }

    fun normalizedToChorusSpeedHz(normalized: Double): Double {
        val clamped = normalized.coerceIn(0.0, 1.0)
        return MIN_CHORUS_SPEED_HZ * (MAX_CHORUS_SPEED_HZ / MIN_CHORUS_SPEED_HZ).pow(clamped)
    }

    fun chorusSpeedHzToNormalized(hz: Double): Double {
        val clamped = hz.coerceIn(MIN_CHORUS_SPEED_HZ, MAX_CHORUS_SPEED_HZ)
        return ln(clamped / MIN_CHORUS_SPEED_HZ) / ln(MAX_CHORUS_SPEED_HZ / MIN_CHORUS_SPEED_HZ)
    }
}
