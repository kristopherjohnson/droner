package net.kristopherjohnson.droner.audio

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * True-stereo modulated delay-line chorus with quadrature LFOs.
 * Pre-allocates its ring buffer on init so [process] performs zero allocations.
 */
class StereoChorus(private val sampleRate: Double) {
    private val bufferSize: Int
    private val bufferMask: Int
    private val buffer: DoubleArray
    private var writeIndex = 0

    private var lfoPhase1 = 0.0
    private var lfoPhase2 = 0.25

    var outLeft: Double = 0.0
        private set
    var outRight: Double = 0.0
        private set

    init {
        val requiredSamples = ceil(sampleRate * 0.1).toInt()
        var size = 1024
        while (size < requiredSamples) {
            size = size shl 1
        }
        bufferSize = size
        bufferMask = size - 1
        buffer = DoubleArray(size)
    }

    fun reset() {
        buffer.fill(0.0)
        writeIndex = 0
        lfoPhase1 = 0.0
        lfoPhase2 = 0.25
        outLeft = 0.0
        outRight = 0.0
    }

    private fun readInterpolated(delaySamples: Double): Double {
        val clampedDelay = delaySamples.coerceIn(1.0, (bufferSize - 2).toDouble())
        val readPos = writeIndex.toDouble() - clampedDelay
        val floorPos = floor(readPos)
        val frac = readPos - floorPos

        val idx0 = floorPos.toInt() and bufferMask
        val idx1 = (idx0 + 1) and bufferMask

        val s0 = buffer[idx0]
        val s1 = buffer[idx1]
        return s0 + frac * (s1 - s0)
    }

    /**
     * Processes a mono cello sample into [outLeft] and [outRight] without allocating a Pair.
     */
    fun process(input: Double, mix: Double, speedHz: Double) {
        buffer[writeIndex] = input

        val clampedSpeed = speedHz.coerceIn(0.01, 10.0)
        val phaseInc1 = clampedSpeed / sampleRate
        val phaseInc2 = (clampedSpeed * 1.17) / sampleRate

        lfoPhase1 += phaseInc1
        if (lfoPhase1 >= 1.0) lfoPhase1 -= 1.0

        lfoPhase2 += phaseInc2
        if (lfoPhase2 >= 1.0) lfoPhase2 -= 1.0

        val twoPi = 2.0 * PI
        val sin1 = sin(lfoPhase1 * twoPi)
        val cos1 = cos(lfoPhase1 * twoPi)
        val sin2 = sin(lfoPhase2 * twoPi)
        val cos2 = cos(lfoPhase2 * twoPi)

        val delayL1 = (0.013 + 0.0038 * sin1) * sampleRate
        val delayL2 = (0.021 + 0.0032 * cos2) * sampleRate
        val delayR1 = (0.015 + 0.0038 * cos1) * sampleRate
        val delayR2 = (0.023 + 0.0032 * sin2) * sampleRate

        val wetL = 0.5 * (readInterpolated(delayL1) + readInterpolated(delayL2))
        val wetR = 0.5 * (readInterpolated(delayR1) + readInterpolated(delayR2))

        writeIndex = (writeIndex + 1) and bufferMask

        val clampedMix = mix.coerceIn(0.0, 1.0)
        val dryGain = 1.0 - 0.35 * clampedMix
        val wetGain = 0.85 * clampedMix

        outLeft = dryGain * input + wetGain * wetL
        outRight = dryGain * input + wetGain * wetR
    }
}
