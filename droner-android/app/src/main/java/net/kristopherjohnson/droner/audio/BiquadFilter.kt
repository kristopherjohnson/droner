package net.kristopherjohnson.droner.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Real-time safe, zero-allocation Direct Form II Transposed biquad filter. */
class BiquadFilter {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    private var z1 = 0.0
    private var z2 = 0.0

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }

    fun setLowPass(cutoffHz: Double, q: Double = 0.7071, sampleRate: Double) {
        val nyquist = sampleRate * 0.45
        val clampedCutoff = cutoffHz.coerceIn(20.0, nyquist)
        val clampedQ = max(q, 0.1)

        val omega = 2.0 * PI * clampedCutoff / sampleRate
        val cosOmega = cos(omega)
        val sinOmega = sin(omega)
        val alpha = sinOmega / (2.0 * clampedQ)

        val a0 = 1.0 + alpha
        b0 = ((1.0 - cosOmega) * 0.5) / a0
        b1 = (1.0 - cosOmega) / a0
        b2 = b0
        a1 = (-2.0 * cosOmega) / a0
        a2 = (1.0 - alpha) / a0
    }

    fun setPeaking(centerHz: Double, q: Double, gainDB: Double, sampleRate: Double) {
        val nyquist = sampleRate * 0.45
        val clampedFreq = centerHz.coerceIn(20.0, nyquist)
        val clampedQ = max(q, 0.1)

        val a = 10.0.pow(gainDB / 40.0)
        val omega = 2.0 * PI * clampedFreq / sampleRate
        val cosOmega = cos(omega)
        val sinOmega = sin(omega)
        val alpha = sinOmega / (2.0 * clampedQ)

        val a0 = 1.0 + alpha / a
        b0 = (1.0 + alpha * a) / a0
        b1 = (-2.0 * cosOmega) / a0
        b2 = (1.0 - alpha * a) / a0
        a1 = (-2.0 * cosOmega) / a0
        a2 = (1.0 - alpha / a) / a0
    }

    fun setBandPass(centerHz: Double, q: Double, sampleRate: Double) {
        val nyquist = sampleRate * 0.45
        val clampedFreq = centerHz.coerceIn(20.0, nyquist)
        val clampedQ = max(q, 0.1)

        val omega = 2.0 * PI * clampedFreq / sampleRate
        val cosOmega = cos(omega)
        val sinOmega = sin(omega)
        val alpha = sinOmega / (2.0 * clampedQ)

        val a0 = 1.0 + alpha
        b0 = alpha / a0
        b1 = 0.0
        b2 = -alpha / a0
        a1 = (-2.0 * cosOmega) / a0
        a2 = (1.0 - alpha) / a0
    }

    fun setHighPass(cutoffHz: Double, q: Double = 0.7071, sampleRate: Double) {
        val nyquist = sampleRate * 0.45
        val clampedCutoff = cutoffHz.coerceIn(5.0, nyquist)
        val clampedQ = max(q, 0.1)

        val omega = 2.0 * PI * clampedCutoff / sampleRate
        val cosOmega = cos(omega)
        val sinOmega = sin(omega)
        val alpha = sinOmega / (2.0 * clampedQ)

        val a0 = 1.0 + alpha
        b0 = ((1.0 + cosOmega) * 0.5) / a0
        b1 = -(1.0 + cosOmega) / a0
        b2 = b0
        a1 = (-2.0 * cosOmega) / a0
        a2 = (1.0 - alpha) / a0
    }

    fun process(input: Double): Double {
        val output = b0 * input + z1
        z1 = b1 * input - a1 * output + z2
        z2 = b2 * input - a2 * output
        return output
    }
}

/** 4-pole (24 dB/octave) cascaded low-pass filter for warm, musical harmonic filtering. */
class CascadedLowPassFilter {
    private val stage1 = BiquadFilter()
    private val stage2 = BiquadFilter()

    fun reset() {
        stage1.reset()
        stage2.reset()
    }

    fun setCutoff(cutoffHz: Double, sampleRate: Double) {
        stage1.setLowPass(cutoffHz = cutoffHz, q = 0.56, sampleRate = sampleRate)
        stage2.setLowPass(cutoffHz = cutoffHz, q = 0.92, sampleRate = sampleRate)
    }

    fun process(input: Double): Double = stage2.process(stage1.process(input))
}
