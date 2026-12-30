import Foundation

/// Real-time safe bowed-cello ambient drone DSP synthesizer.
///
/// Signal chain:
/// 1. 3 slightly detuned PolyBLEP sawtooth oscillators with subtle organic bow pitch drift & vibrato
/// 2. Subtle sub-fundamental sine warmth + bandpass-filtered bow rosin texture
/// 3. Cello wooden body acoustic formant resonator (A0 air cavity, B1 wood body, singing throat, bridge presence)
/// 4. User-controlled 24 dB/oct low-pass filter
/// 5. Stereo quadrature modulated chorus (level + speed)
/// 6. Smooth 2.5-second fade-in / fade-out envelope + volume + soft saturation limiter
/// Exclusively accessed on the CoreAudio real-time render thread once attached to AVAudioSourceNode.
final class CelloDroneDSP: @unchecked Sendable {
    let sampleRate: Double

    /// Duration of the fade-in and fade-out ramps in seconds.
    static let fadeDurationSeconds: Double = 2.5

    // Oscillator phases (3 bowed string voices + 1 subtle sub-warmth oscillator)
    private var phase1: Double = 0.0
    private var phase2: Double = 0.37
    private var phase3: Double = 0.71
    private var subPhase: Double = 0.13

    // Organic vibrato & bow drift LFO phases
    private var vibratoPhase: Double = 0.0
    private var driftPhase1: Double = 0.19
    private var driftPhase2: Double = 0.63

    // Deterministic XorShift64 PRNG for zero-allocation bow rosin noise
    private var noiseState: UInt64 = 0x9E37_79B9_7F4A_7C15

    // Cello acoustic body formant filters (cascaded peaking EQ matching measured cello body modes)
    private var bodyAirA0 = BiquadFilter()       // ~98 Hz Helmholtz air resonance
    private var bodyWoodB1 = BiquadFilter()      // ~195 Hz Main wood body resonance
    private var bodyThroat = BiquadFilter()      // ~480 Hz Warm singing cello formant
    private var bodyBridge = BiquadFilter()      // ~1180 Hz Bridge / bowed articulation presence
    private var bodyHighRoll = BiquadFilter()    // ~3600 Hz Natural wooden string damping
    private var dcBlocker = BiquadFilter()       // 14 Hz DC blocker
    private var rosinFilter = BiquadFilter()     // ~1400 Hz Bandpass for subtle horsehair bow texture

    // User-controlled 24 dB/oct low-pass filter
    private var userLowPass = CascadedLowPassFilter()
    private var lastAppliedCutoffHz: Double = -1.0

    // Stereo chorus
    private let stereoChorus: StereoChorus

    // Smoothed parameters (per-sample one-pole smoothing prevents zipper noise & clicks)
    private var smoothedFrequencyHz: Double
    private var smoothedVolume: Double
    private var smoothedCutoffHz: Double
    private var smoothedChorusLevel: Double
    private var smoothedChorusSpeedHz: Double

    // Linear ramp progress 0.0...1.0 shaped with a smooth S-curve for natural fade-in/out
    private var fadeProgress: Double = 0.0
    private var envelopeValue: Double = 0.0

    private let fadeStepPerSample: Double
    private let pitchSmoothingCoeff: Double
    private let paramSmoothingCoeff: Double

    init(
        sampleRate: Double,
        initialFrequencyHz: Double = MusicalPitch(note: .c, octave: 2).frequencyHz,
        initialVolume: Double = 0.75,
        initialCutoffHz: Double = 3200.0,
        initialChorusLevel: Double = 0.35,
        initialChorusSpeedHz: Double = 0.35
    ) {
        self.sampleRate = sampleRate
        self.stereoChorus = StereoChorus(sampleRate: sampleRate)

        self.smoothedFrequencyHz = initialFrequencyHz
        self.smoothedVolume = initialVolume
        self.smoothedCutoffHz = initialCutoffHz
        self.smoothedChorusLevel = initialChorusLevel
        self.smoothedChorusSpeedHz = initialChorusSpeedHz

        self.fadeStepPerSample = 1.0 / max(Self.fadeDurationSeconds * sampleRate, 1.0)
        // ~70 ms portamento when changing note/octave so drone transitions smoothly
        self.pitchSmoothingCoeff = 1.0 - exp(-1.0 / (0.070 * sampleRate))
        // ~20 ms smoothing for sliders (volume, filter, chorus)
        self.paramSmoothingCoeff = 1.0 - exp(-1.0 / (0.020 * sampleRate))

        configureCelloBodyFilters()
        userLowPass.setCutoff(initialCutoffHz, sampleRate: sampleRate)
        lastAppliedCutoffHz = initialCutoffHz
    }

    private func configureCelloBodyFilters() {
        bodyAirA0.setPeaking(centerHz: 98.0, q: 2.2, gainDB: 5.5, sampleRate: sampleRate)
        bodyWoodB1.setPeaking(centerHz: 195.0, q: 2.0, gainDB: 4.5, sampleRate: sampleRate)
        bodyThroat.setPeaking(centerHz: 480.0, q: 1.8, gainDB: 3.0, sampleRate: sampleRate)
        bodyBridge.setPeaking(centerHz: 1180.0, q: 2.2, gainDB: 2.5, sampleRate: sampleRate)
        bodyHighRoll.setLowPass(cutoffHz: 3600.0, q: 0.65, sampleRate: sampleRate)
        dcBlocker.setHighPass(cutoffHz: 14.0, q: 0.7071, sampleRate: sampleRate)
        rosinFilter.setBandPass(centerHz: 1450.0, q: 1.6, sampleRate: sampleRate)
    }

    func reset() {
        fadeProgress = 0.0
        envelopeValue = 0.0
        bodyAirA0.reset()
        bodyWoodB1.reset()
        bodyThroat.reset()
        bodyBridge.reset()
        bodyHighRoll.reset()
        dcBlocker.reset()
        rosinFilter.reset()
        userLowPass.reset()
        stereoChorus.reset()
    }

    /// Current smoothed fade envelope in `0.0...1.0`.
    var currentEnvelope: Double {
        envelopeValue
    }

    /// Band-limited PolyBLEP correction for a sawtooth discontinuity at phase wrap.
    @inline(__always)
    private func polyBLEP(t: Double, dt: Double) -> Double {
        if t < dt {
            let x = t / dt
            return x + x - x * x - 1.0
        } else if t > 1.0 - dt {
            let x = (t - 1.0) / dt
            return x * x + x + x + 1.0
        }
        return 0.0
    }

    /// Fast zero-allocation white noise in `-1.0...1.0`.
    @inline(__always)
    private func nextWhiteNoise() -> Double {
        var x = noiseState
        x ^= x << 13
        x ^= x >> 7
        x ^= x << 17
        noiseState = x
        // Map upper 53 bits to [-1.0, 1.0]
        let unit = Double(x >> 11) * (1.0 / Double(1 << 53))
        return unit * 2.0 - 1.0
    }

    /// Renders `frameCount` stereo frames using live parameters from `AtomicDroneParameters`.
    func render(
        left: UnsafeMutablePointer<Float>,
        right: UnsafeMutablePointer<Float>,
        frameCount: Int,
        parameters: AtomicDroneParameters
    ) {
        let isPlaying = parameters.isPlaying
        let targetFreq = Double(parameters.frequencyHz)
        let targetVolume = Double(parameters.volume)
        let targetCutoff = Double(parameters.lowPassCutoffHz)
        let targetChorusLevel = Double(parameters.chorusLevel)
        let targetChorusSpeed = Double(parameters.chorusSpeedHz)

        render(
            left: left,
            right: right,
            frameCount: frameCount,
            isPlaying: isPlaying,
            targetFrequencyHz: targetFreq,
            targetVolume: targetVolume,
            targetCutoffHz: targetCutoff,
            targetChorusLevel: targetChorusLevel,
            targetChorusSpeedHz: targetChorusSpeed
        )

        parameters.currentEnvelope = Float(envelopeValue)
    }

    /// Pure render method with explicit parameters (ideal for deterministic unit tests).
    func render(
        left: UnsafeMutablePointer<Float>,
        right: UnsafeMutablePointer<Float>,
        frameCount: Int,
        isPlaying: Bool,
        targetFrequencyHz: Double,
        targetVolume: Double,
        targetCutoffHz: Double,
        targetChorusLevel: Double,
        targetChorusSpeedHz: Double
    ) {
        let clampedTargetFreq = min(max(targetFrequencyHz, 12.0), sampleRate * 0.25)
        let clampedTargetVol = min(max(targetVolume, 0.0), 1.0)
        let clampedTargetCutoff = min(max(targetCutoffHz, ParameterMapping.minCutoffHz), ParameterMapping.maxCutoffHz)
        let clampedChorusLevel = min(max(targetChorusLevel, 0.0), 1.0)
        let clampedChorusSpeed = min(max(targetChorusSpeedHz, ParameterMapping.minChorusSpeedHz), ParameterMapping.maxChorusSpeedHz)

        let invSampleRate = 1.0 / sampleRate
        let twoPi = 2.0 * Double.pi

        // Detune ratios for rich 3-string / small cello ensemble warmth
        let detuneUp = 1.0028     // ~+4.8 cents
        let detuneDown = 0.9971   // ~-5.0 cents

        // Update filter coefficients every 16 samples when cutoff is moving
        var filterUpdateCounter = 0

        for i in 0..<frameCount {
            // 1. Fade-in / fade-out linear progress -> smooth cosine/S-curve envelope
            if isPlaying {
                fadeProgress = min(1.0, fadeProgress + fadeStepPerSample)
            } else {
                fadeProgress = max(0.0, fadeProgress - fadeStepPerSample)
            }

            // Smooth cosine S-curve (equal-feel ambient swell with zero slope at 0 and 1)
            let smoothCurve = 0.5 - 0.5 * cos(Double.pi * fadeProgress)
            // Slight perceptual power curve for natural acoustic fade-out tail
            envelopeValue = smoothCurve * smoothCurve

            // Fast path when fully faded out and stopped
            if !isPlaying && fadeProgress <= 0.0 {
                smoothedFrequencyHz = clampedTargetFreq
                smoothedVolume = clampedTargetVol
                smoothedCutoffHz = clampedTargetCutoff
                smoothedChorusLevel = clampedChorusLevel
                smoothedChorusSpeedHz = clampedChorusSpeed
                left[i] = 0.0
                right[i] = 0.0
                continue
            }

            // 2. Smooth parameters per-sample
            smoothedFrequencyHz += (clampedTargetFreq - smoothedFrequencyHz) * pitchSmoothingCoeff
            smoothedVolume += (clampedTargetVol - smoothedVolume) * paramSmoothingCoeff
            smoothedCutoffHz += (clampedTargetCutoff - smoothedCutoffHz) * paramSmoothingCoeff
            smoothedChorusLevel += (clampedChorusLevel - smoothedChorusLevel) * paramSmoothingCoeff
            smoothedChorusSpeedHz += (clampedChorusSpeed - smoothedChorusSpeedHz) * paramSmoothingCoeff

            if filterUpdateCounter == 0 {
                if abs(smoothedCutoffHz - lastAppliedCutoffHz) > 0.25 {
                    userLowPass.setCutoff(smoothedCutoffHz, sampleRate: sampleRate)
                    lastAppliedCutoffHz = smoothedCutoffHz
                }
            }
            filterUpdateCounter = (filterUpdateCounter + 1) & 15

            // 3. Organic cello vibrato (~4.9 Hz, subtle ±7 cents) & slow bow pressure drift (~0.19 Hz)
            vibratoPhase += 4.9 * invSampleRate
            if vibratoPhase >= 1.0 { vibratoPhase -= 1.0 }
            driftPhase1 += 0.19 * invSampleRate
            if driftPhase1 >= 1.0 { driftPhase1 -= 1.0 }
            driftPhase2 += 0.31 * invSampleRate
            if driftPhase2 >= 1.0 { driftPhase2 -= 1.0 }

            let vibratoMod = 1.0 + 0.0032 * sin(vibratoPhase * twoPi) * (0.6 + 0.4 * sin(driftPhase1 * twoPi))
            let driftMod2 = 1.0 + 0.0014 * sin(driftPhase1 * twoPi)
            let driftMod3 = 1.0 + 0.0016 * sin(driftPhase2 * twoPi)

            let baseFreq = smoothedFrequencyHz * vibratoMod
            let dt1 = baseFreq * invSampleRate
            let dt2 = (baseFreq * detuneUp * driftMod2) * invSampleRate
            let dt3 = (baseFreq * detuneDown * driftMod3) * invSampleRate
            let dtSub = baseFreq * invSampleRate

            // 4. Advance PolyBLEP sawtooth oscillators (bowed Helmholtz string excitation)
            phase1 += dt1
            if phase1 >= 1.0 { phase1 -= 1.0 }
            let saw1 = (2.0 * phase1 - 1.0) - polyBLEP(t: phase1, dt: dt1)

            phase2 += dt2
            if phase2 >= 1.0 { phase2 -= 1.0 }
            let saw2 = (2.0 * phase2 - 1.0) - polyBLEP(t: phase2, dt: dt2)

            phase3 += dt3
            if phase3 >= 1.0 { phase3 -= 1.0 }
            let saw3 = (2.0 * phase3 - 1.0) - polyBLEP(t: phase3, dt: dt3)

            // Fundamental sine reinforcement adds deep cello chest warmth
            subPhase += dtSub
            if subPhase >= 1.0 { subPhase -= 1.0 }
            let fundamentalWarmth = sin(subPhase * twoPi)

            // Subtle bow-hair rosin texture modulated gently by slow bow drift
            let bowPressure = 0.75 + 0.25 * sin(driftPhase2 * twoPi)
            let rosin = rosinFilter.process(nextWhiteNoise()) * 0.028 * bowPressure

            let rawString = (0.44 * saw1 + 0.24 * saw2 + 0.24 * saw3 + 0.22 * fundamentalWarmth) * 0.55 + rosin

            // 5. Cello wooden body acoustic formant shaping
            var shaped = bodyAirA0.process(rawString)
            shaped = bodyWoodB1.process(shaped)
            shaped = bodyThroat.process(shaped)
            shaped = bodyBridge.process(shaped)
            shaped = bodyHighRoll.process(shaped)
            shaped = dcBlocker.process(shaped)

            // 6. User-controlled 24 dB/oct low-pass filter
            let filtered = userLowPass.process(shaped)

            // 7. Stereo quadrature chorus
            let (chorusL, chorusR) = stereoChorus.process(
                input: filtered,
                mix: smoothedChorusLevel,
                speedHz: smoothedChorusSpeedHz
            )

            // 8. Perceptual volume curve + fade envelope + soft limiter
            let volumeGain = smoothedVolume * smoothedVolume
            let gain = volumeGain * envelopeValue * 0.75

            let outL = tanh(chorusL * gain)
            let outR = tanh(chorusR * gain)

            left[i] = Float(outL)
            right[i] = Float(outR)
        }
    }
}
