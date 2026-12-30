package net.kristopherjohnson.droner.audio

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Zero-allocation stereo cathedral algorithmic reverb (8 damped parallel comb filters +
 * 4 series all-pass diffusers per channel, scaled cleanly to any sample rate).
 *
 * Avoids OEM inconsistencies in Android's system PresetReverb / EnvironmentalReverb effects
 * and provides a lush, consistent ambient cathedral tail on every device.
 */
class StereoReverb(sampleRate: Double) {
    private class CombFilter(size: Int) {
        private val buffer = DoubleArray(max(size, 1))
        private var index = 0
        private var filterStore = 0.0

        fun reset() {
            buffer.fill(0.0)
            index = 0
            filterStore = 0.0
        }

        fun process(input: Double, feedback: Double, damp1: Double, damp2: Double): Double {
            val output = buffer[index]
            filterStore = (output * damp2) + (filterStore * damp1)
            // Flush subnormals to prevent CPU spikes on silence
            if (filterStore > -1e-18 && filterStore < 1e-18) filterStore = 0.0
            buffer[index] = input + (filterStore * feedback)
            index++
            if (index >= buffer.size) index = 0
            return output
        }
    }

    private class AllPassFilter(size: Int) {
        private val buffer = DoubleArray(max(size, 1))
        private var index = 0

        fun reset() {
            buffer.fill(0.0)
            index = 0
        }

        fun process(input: Double): Double {
            val buffered = buffer[index]
            val output = -input + buffered
            var next = input + (buffered * ALLPASS_FEEDBACK)
            if (next > -1e-18 && next < 1e-18) next = 0.0
            buffer[index] = next
            index++
            if (index >= buffer.size) index = 0
            return output
        }
    }

    private val combsL: Array<CombFilter>
    private val combsR: Array<CombFilter>
    private val allPassesL: Array<AllPassFilter>
    private val allPassesR: Array<AllPassFilter>

    var outLeft: Double = 0.0
        private set
    var outRight: Double = 0.0
        private set

    init {
        val scale = sampleRate / 44_100.0
        val spread = (STEREO_SPREAD * scale).roundToInt()
        combsL = Array(COMB_TUNINGS.size) { i ->
            CombFilter((COMB_TUNINGS[i] * scale).roundToInt())
        }
        combsR = Array(COMB_TUNINGS.size) { i ->
            CombFilter((COMB_TUNINGS[i] * scale).roundToInt() + spread)
        }
        allPassesL = Array(ALLPASS_TUNINGS.size) { i ->
            AllPassFilter((ALLPASS_TUNINGS[i] * scale).roundToInt())
        }
        allPassesR = Array(ALLPASS_TUNINGS.size) { i ->
            AllPassFilter((ALLPASS_TUNINGS[i] * scale).roundToInt() + spread)
        }
    }

    fun reset() {
        for (comb in combsL) comb.reset()
        for (comb in combsR) comb.reset()
        for (ap in allPassesL) ap.reset()
        for (ap in allPassesR) ap.reset()
        outLeft = 0.0
        outRight = 0.0
    }

    /**
     * Processes a stereo input pair into [outLeft] and [outRight] with wet/dry [mix] in `0.0..1.0`.
     */
    fun process(inLeft: Double, inRight: Double, mix: Double) {
        val clampedMix = mix.coerceIn(0.0, 1.0)
        // Cross-fed stereo input produces spacious, balanced ambient decay
        val inputL = (inLeft * 0.7 + inRight * 0.3) * FIXED_INPUT_GAIN
        val inputR = (inRight * 0.7 + inLeft * 0.3) * FIXED_INPUT_GAIN

        var sumL = 0.0
        var sumR = 0.0
        for (i in combsL.indices) {
            sumL += combsL[i].process(inputL, CATHEDRAL_FEEDBACK, DAMP_1, DAMP_2)
            sumR += combsR[i].process(inputR, CATHEDRAL_FEEDBACK, DAMP_1, DAMP_2)
        }

        var wetL = sumL
        var wetR = sumR
        for (i in allPassesL.indices) {
            wetL = allPassesL[i].process(wetL)
            wetR = allPassesR[i].process(wetR)
        }

        // Cross-blend slight stereo width while keeping wet/dry energy consistent
        val stereoWetL = wetL * 0.85 + wetR * 0.15
        val stereoWetR = wetR * 0.85 + wetL * 0.15

        val dryGain = 1.0 - clampedMix * 0.55
        val wetGain = clampedMix * 1.35

        outLeft = inLeft * dryGain + stereoWetL * wetGain
        outRight = inRight * dryGain + stereoWetR * wetGain
    }

    companion object {
        // Classic Schroeder-Moorer / Freeverb prime-like delay lengths at 44.1 kHz,
        // stretched ~1.22x for a deeper cathedral space.
        private val COMB_TUNINGS = intArrayOf(1361, 1451, 1559, 1657, 1747, 1831, 1913, 1987)
        private val ALLPASS_TUNINGS = intArrayOf(677, 541, 419, 277)
        private const val STEREO_SPREAD = 29

        private const val FIXED_INPUT_GAIN = 0.055
        private const val CATHEDRAL_FEEDBACK = 0.925
        private const val DAMP_1 = 0.30
        private const val DAMP_2 = 1.0 - DAMP_1
        private const val ALLPASS_FEEDBACK = 0.5
    }
}
