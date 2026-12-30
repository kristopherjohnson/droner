package net.kristopherjohnson.droner.audio

import net.kristopherjohnson.droner.model.MusicalPitch
import net.kristopherjohnson.droner.model.NoteName
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Real-time safe bowed-cello ambient drone DSP synthesizer.
 *
 * Signal chain (mirrors the iOS implementation):
 * 1. 3 slightly detuned PolyBLEP sawtooth oscillators with subtle organic bow pitch drift & vibrato
 * 2. Fundamental sine warmth + bandpass-filtered bow rosin texture
 * 3. Cello wooden body acoustic formant resonator (A0 air cavity, B1 wood body, throat, bridge)
 * 4. User-controlled 24 dB/oct cascaded low-pass filter
 * 5. Quadrature dual-voice stereo chorus (level + speed)
 * 6. Smooth 2.5-second squared-cosine fade envelope + perceptual volume + soft limiter
 * 7. Stereo cathedral reverb (positioned post-envelope so the reverb tail decays naturally on Stop)
 */
class CelloDroneDSP(
    val sampleRate: Double,
    initialFrequencyHz: Double = MusicalPitch(NoteName.C, 2).frequencyHz,
    initialVolume: Double = 0.75,
    initialCutoffHz: Double = 3200.0,
    initialReverbLevel: Double = 0.45,
    initialChorusLevel: Double = 0.35,
    initialChorusSpeedHz: Double = 0.35
) {
    // Oscillator phases
    private var phase1 = 0.0
    private var phase2 = 0.37
    private var phase3 = 0.71
    private var subPhase = 0.13

    // Organic vibrato & bow drift LFO phases
    private var vibratoPhase = 0.0
    private var driftPhase1 = 0.19
    private var driftPhase2 = 0.63

    // Deterministic XorShift64 PRNG for zero-allocation bow rosin noise
    private var noiseState: Long = -0x61C8864680B583EB

    // Cello acoustic body formant filters
    private val bodyAirA0 = BiquadFilter()
    private val bodyWoodB1 = BiquadFilter()
    private val bodyThroat = BiquadFilter()
    private val bodyBridge = BiquadFilter()
    private val bodyHighRoll = BiquadFilter()
    private val dcBlocker = BiquadFilter()
    private val rosinFilter = BiquadFilter()

    // User-controlled 24 dB/oct low-pass filter
    private val userLowPass = CascadedLowPassFilter()
    private var lastAppliedCutoffHz = -1.0

    // Stereo effects
    private val stereoChorus = StereoChorus(sampleRate)
    private val stereoReverb = StereoReverb(sampleRate)

    // Smoothed parameters
    private var smoothedFrequencyHz = initialFrequencyHz
    private var smoothedVolume = initialVolume
    private var smoothedCutoffHz = initialCutoffHz
    private var smoothedReverbLevel = initialReverbLevel
    private var smoothedChorusLevel = initialChorusLevel
    private var smoothedChorusSpeedHz = initialChorusSpeedHz

    // Fade ramp progress (0.0..1.0) and smooth S-curve envelope
    private var fadeProgress = 0.0
    private var envelopeValue = 0.0

    // Tracks remaining reverb tail samples after dry envelope reaches zero so fully idle output is exact 0.0
    private var tailSamplesRemaining = 0

    private val fadeStepPerSample = 1.0 / max(FADE_DURATION_SECONDS * sampleRate, 1.0)
    private val pitchSmoothingCoeff = 1.0 - exp(-1.0 / (0.070 * sampleRate))
    private val paramSmoothingCoeff = 1.0 - exp(-1.0 / (0.020 * sampleRate))
    private val reverbTailTotalSamples = (REVERB_TAIL_SECONDS * sampleRate).toInt()

    val currentEnvelope: Double
        get() = envelopeValue

    init {
        configureCelloBodyFilters()
        userLowPass.setCutoff(initialCutoffHz, sampleRate)
        lastAppliedCutoffHz = initialCutoffHz
    }

    private fun configureCelloBodyFilters() {
        bodyAirA0.setPeaking(centerHz = 98.0, q = 2.2, gainDB = 5.5, sampleRate = sampleRate)
        bodyWoodB1.setPeaking(centerHz = 195.0, q = 2.0, gainDB = 4.5, sampleRate = sampleRate)
        bodyThroat.setPeaking(centerHz = 480.0, q = 1.8, gainDB = 3.0, sampleRate = sampleRate)
        bodyBridge.setPeaking(centerHz = 1180.0, q = 2.2, gainDB = 2.5, sampleRate = sampleRate)
        bodyHighRoll.setLowPass(cutoffHz = 3600.0, q = 0.65, sampleRate = sampleRate)
        dcBlocker.setHighPass(cutoffHz = 14.0, q = 0.7071, sampleRate = sampleRate)
        rosinFilter.setBandPass(centerHz = 1450.0, q = 1.6, sampleRate = sampleRate)
    }

    fun reset() {
        fadeProgress = 0.0
        envelopeValue = 0.0
        tailSamplesRemaining = 0
        bodyAirA0.reset()
        bodyWoodB1.reset()
        bodyThroat.reset()
        bodyBridge.reset()
        bodyHighRoll.reset()
        dcBlocker.reset()
        rosinFilter.reset()
        userLowPass.reset()
        stereoChorus.reset()
        stereoReverb.reset()
    }

    private fun polyBLEP(t: Double, dt: Double): Double {
        if (t < dt) {
            val x = t / dt
            return x + x - x * x - 1.0
        } else if (t > 1.0 - dt) {
            val x = (t - 1.0) / dt
            return x * x + x + x + 1.0
        }
        return 0.0
    }

    private fun nextWhiteNoise(): Double {
        var x = noiseState
        x = x xor (x shl 13)
        x = x xor (x ushr 7)
        x = x xor (x shl 17)
        noiseState = x
        val unit = (x ushr 11).toDouble() * (1.0 / (1L shl 53).toDouble())
        return unit * 2.0 - 1.0
    }

    /** Renders interleaved stereo Float frames using live [AtomicDroneParameters]. */
    fun renderInterleaved(
        output: FloatArray,
        frameCount: Int,
        parameters: AtomicDroneParameters
    ) {
        renderInterleaved(
            output = output,
            frameCount = frameCount,
            isPlaying = parameters.isPlaying,
            targetFrequencyHz = parameters.frequencyHz.toDouble(),
            targetVolume = parameters.volume.toDouble(),
            targetCutoffHz = parameters.lowPassCutoffHz.toDouble(),
            targetReverbLevel = parameters.reverbLevel.toDouble(),
            targetChorusLevel = parameters.chorusLevel.toDouble(),
            targetChorusSpeedHz = parameters.chorusSpeedHz.toDouble()
        )
        parameters.currentEnvelope = envelopeValue.toFloat()
    }

    /** Pure render method writing interleaved stereo frames `[L0, R0, L1, R1, ...]`. */
    fun renderInterleaved(
        output: FloatArray,
        frameCount: Int,
        isPlaying: Boolean,
        targetFrequencyHz: Double,
        targetVolume: Double,
        targetCutoffHz: Double,
        targetReverbLevel: Double,
        targetChorusLevel: Double,
        targetChorusSpeedHz: Double
    ) {
        val clampedTargetFreq = targetFrequencyHz.coerceIn(12.0, sampleRate * 0.25)
        val clampedTargetVol = targetVolume.coerceIn(0.0, 1.0)
        val clampedTargetCutoff = targetCutoffHz.coerceIn(
            ParameterMapping.MIN_CUTOFF_HZ,
            ParameterMapping.MAX_CUTOFF_HZ
        )
        val clampedReverbLevel = targetReverbLevel.coerceIn(0.0, 1.0)
        val clampedChorusLevel = targetChorusLevel.coerceIn(0.0, 1.0)
        val clampedChorusSpeed = targetChorusSpeedHz.coerceIn(
            ParameterMapping.MIN_CHORUS_SPEED_HZ,
            ParameterMapping.MAX_CHORUS_SPEED_HZ
        )

        val invSampleRate = 1.0 / sampleRate
        val twoPi = 2.0 * PI

        val detuneUp = 1.0028
        val detuneDown = 0.9971

        var filterUpdateCounter = 0

        for (i in 0 until frameCount) {
            val idx = i * 2

            // 1. Fade-in / fade-out envelope
            if (isPlaying) {
                fadeProgress = min(1.0, fadeProgress + fadeStepPerSample)
                tailSamplesRemaining = reverbTailTotalSamples
            } else {
                fadeProgress = max(0.0, fadeProgress - fadeStepPerSample)
            }

            val smoothCurve = 0.5 - 0.5 * cos(PI * fadeProgress)
            envelopeValue = smoothCurve * smoothCurve

            // Fully stopped and reverb tail finished -> exact silence fast path
            if (!isPlaying && fadeProgress <= 0.0) {
                smoothedFrequencyHz = clampedTargetFreq
                smoothedVolume = clampedTargetVol
                smoothedCutoffHz = clampedTargetCutoff
                smoothedReverbLevel = clampedReverbLevel
                smoothedChorusLevel = clampedChorusLevel
                smoothedChorusSpeedHz = clampedChorusSpeed

                if (tailSamplesRemaining <= 0 || smoothedReverbLevel <= 0.0001) {
                    tailSamplesRemaining = 0
                    output[idx] = 0.0f
                    output[idx + 1] = 0.0f
                    continue
                }

                // Let cathedral reverb tail decay naturally into silence
                tailSamplesRemaining--
                stereoReverb.process(0.0, 0.0, smoothedReverbLevel)
                output[idx] = tanh(stereoReverb.outLeft).toFloat()
                output[idx + 1] = tanh(stereoReverb.outRight).toFloat()
                continue
            }

            // 2. Smooth parameters per-sample
            smoothedFrequencyHz += (clampedTargetFreq - smoothedFrequencyHz) * pitchSmoothingCoeff
            smoothedVolume += (clampedTargetVol - smoothedVolume) * paramSmoothingCoeff
            smoothedCutoffHz += (clampedTargetCutoff - smoothedCutoffHz) * paramSmoothingCoeff
            smoothedReverbLevel += (clampedReverbLevel - smoothedReverbLevel) * paramSmoothingCoeff
            smoothedChorusLevel += (clampedChorusLevel - smoothedChorusLevel) * paramSmoothingCoeff
            smoothedChorusSpeedHz += (clampedChorusSpeed - smoothedChorusSpeedHz) * paramSmoothingCoeff

            if (filterUpdateCounter == 0 && abs(smoothedCutoffHz - lastAppliedCutoffHz) > 0.25) {
                userLowPass.setCutoff(smoothedCutoffHz, sampleRate)
                lastAppliedCutoffHz = smoothedCutoffHz
            }
            filterUpdateCounter = (filterUpdateCounter + 1) and 15

            // 3. Organic cello vibrato (~4.9 Hz) & slow bow pressure drift (~0.19 / 0.31 Hz)
            vibratoPhase += 4.9 * invSampleRate
            if (vibratoPhase >= 1.0) vibratoPhase -= 1.0
            driftPhase1 += 0.19 * invSampleRate
            if (driftPhase1 >= 1.0) driftPhase1 -= 1.0
            driftPhase2 += 0.31 * invSampleRate
            if (driftPhase2 >= 1.0) driftPhase2 -= 1.0

            val vibratoMod = 1.0 + 0.0032 * sin(vibratoPhase * twoPi) * (0.6 + 0.4 * sin(driftPhase1 * twoPi))
            val driftMod2 = 1.0 + 0.0014 * sin(driftPhase1 * twoPi)
            val driftMod3 = 1.0 + 0.0016 * sin(driftPhase2 * twoPi)

            val baseFreq = smoothedFrequencyHz * vibratoMod
            val dt1 = baseFreq * invSampleRate
            val dt2 = (baseFreq * detuneUp * driftMod2) * invSampleRate
            val dt3 = (baseFreq * detuneDown * driftMod3) * invSampleRate
            val dtSub = baseFreq * invSampleRate

            // 4. Advance PolyBLEP sawtooth oscillators + fundamental warmth + rosin noise
            phase1 += dt1
            if (phase1 >= 1.0) phase1 -= 1.0
            val saw1 = (2.0 * phase1 - 1.0) - polyBLEP(phase1, dt1)

            phase2 += dt2
            if (phase2 >= 1.0) phase2 -= 1.0
            val saw2 = (2.0 * phase2 - 1.0) - polyBLEP(phase2, dt2)

            phase3 += dt3
            if (phase3 >= 1.0) phase3 -= 1.0
            val saw3 = (2.0 * phase3 - 1.0) - polyBLEP(phase3, dt3)

            subPhase += dtSub
            if (subPhase >= 1.0) subPhase -= 1.0
            val fundamentalWarmth = sin(subPhase * twoPi)

            val bowPressure = 0.75 + 0.25 * sin(driftPhase2 * twoPi)
            val rosin = rosinFilter.process(nextWhiteNoise()) * 0.028 * bowPressure

            val rawString = (0.44 * saw1 + 0.24 * saw2 + 0.24 * saw3 + 0.22 * fundamentalWarmth) * 0.55 + rosin

            // 5. Cello wooden body acoustic formant bank
            var shaped = bodyAirA0.process(rawString)
            shaped = bodyWoodB1.process(shaped)
            shaped = bodyThroat.process(shaped)
            shaped = bodyBridge.process(shaped)
            shaped = bodyHighRoll.process(shaped)
            shaped = dcBlocker.process(shaped)

            // 6. User 24 dB/oct low-pass filter
            val filtered = userLowPass.process(shaped)

            // 7. Stereo quadrature chorus
            stereoChorus.process(filtered, smoothedChorusLevel, smoothedChorusSpeedHz)

            // 8. Perceptual volume curve + fade envelope
            val volumeGain = smoothedVolume * smoothedVolume
            val gain = volumeGain * envelopeValue * 0.75

            val dryL = stereoChorus.outLeft * gain
            val dryR = stereoChorus.outRight * gain

            // 9. Stereo cathedral reverb + soft limiter
            stereoReverb.process(dryL, dryR, smoothedReverbLevel)
            output[idx] = tanh(stereoReverb.outLeft).toFloat()
            output[idx + 1] = tanh(stereoReverb.outRight).toFloat()
        }
    }

    companion object {
        const val FADE_DURATION_SECONDS = 2.5
        const val REVERB_TAIL_SECONDS = 3.5
    }
}
