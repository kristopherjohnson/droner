import Foundation

/// Real-time safe, zero-allocation Direct Form II Transposed biquad filter.
struct BiquadFilter {
    private var b0: Double = 1.0
    private var b1: Double = 0.0
    private var b2: Double = 0.0
    private var a1: Double = 0.0
    private var a2: Double = 0.0

    private var z1: Double = 0.0
    private var z2: Double = 0.0

    mutating func reset() {
        z1 = 0.0
        z2 = 0.0
    }

    /// Configures a 2nd-order Butterworth / resonant low-pass filter.
    mutating func setLowPass(cutoffHz: Double, q: Double = 0.7071, sampleRate: Double) {
        let nyquist = sampleRate * 0.45
        let clampedCutoff = min(max(cutoffHz, 20.0), nyquist)
        let clampedQ = max(q, 0.1)

        let omega = 2.0 * Double.pi * clampedCutoff / sampleRate
        let cosOmega = cos(omega)
        let sinOmega = sin(omega)
        let alpha = sinOmega / (2.0 * clampedQ)

        let a0 = 1.0 + alpha
        b0 = ((1.0 - cosOmega) * 0.5) / a0
        b1 = (1.0 - cosOmega) / a0
        b2 = b0
        a1 = (-2.0 * cosOmega) / a0
        a2 = (1.0 - alpha) / a0
    }

    /// Configures a peaking EQ filter (used to shape cello body acoustic formants).
    mutating func setPeaking(centerHz: Double, q: Double, gainDB: Double, sampleRate: Double) {
        let nyquist = sampleRate * 0.45
        let clampedFreq = min(max(centerHz, 20.0), nyquist)
        let clampedQ = max(q, 0.1)

        let a = pow(10.0, gainDB / 40.0)
        let omega = 2.0 * Double.pi * clampedFreq / sampleRate
        let cosOmega = cos(omega)
        let sinOmega = sin(omega)
        let alpha = sinOmega / (2.0 * clampedQ)

        let a0 = 1.0 + alpha / a
        b0 = (1.0 + alpha * a) / a0
        b1 = (-2.0 * cosOmega) / a0
        b2 = (1.0 - alpha * a) / a0
        a1 = (-2.0 * cosOmega) / a0
        a2 = (1.0 - alpha / a) / a0
    }

    /// Configures a constant-0dB-peak bandpass filter (used for subtle bow rosin noise).
    mutating func setBandPass(centerHz: Double, q: Double, sampleRate: Double) {
        let nyquist = sampleRate * 0.45
        let clampedFreq = min(max(centerHz, 20.0), nyquist)
        let clampedQ = max(q, 0.1)

        let omega = 2.0 * Double.pi * clampedFreq / sampleRate
        let cosOmega = cos(omega)
        let sinOmega = sin(omega)
        let alpha = sinOmega / (2.0 * clampedQ)

        let a0 = 1.0 + alpha
        b0 = alpha / a0
        b1 = 0.0
        b2 = -alpha / a0
        a1 = (-2.0 * cosOmega) / a0
        a2 = (1.0 - alpha) / a0
    }

    /// Configures a gentle high-pass filter (removes DC offset / sub-audible rumble).
    mutating func setHighPass(cutoffHz: Double, q: Double = 0.7071, sampleRate: Double) {
        let nyquist = sampleRate * 0.45
        let clampedCutoff = min(max(cutoffHz, 5.0), nyquist)
        let clampedQ = max(q, 0.1)

        let omega = 2.0 * Double.pi * clampedCutoff / sampleRate
        let cosOmega = cos(omega)
        let sinOmega = sin(omega)
        let alpha = sinOmega / (2.0 * clampedQ)

        let a0 = 1.0 + alpha
        b0 = ((1.0 + cosOmega) * 0.5) / a0
        b1 = -(1.0 + cosOmega) / a0
        b2 = b0
        a1 = (-2.0 * cosOmega) / a0
        a2 = (1.0 - alpha) / a0
    }

    @inline(__always)
    mutating func process(_ input: Double) -> Double {
        let output = b0 * input + z1
        z1 = b1 * input - a1 * output + z2
        z2 = b2 * input - a2 * output
        return output
    }
}

/// 4-pole (24 dB/octave) cascaded low-pass filter for warm, musical harmonic filtering.
struct CascadedLowPassFilter {
    private var stage1 = BiquadFilter()
    private var stage2 = BiquadFilter()

    mutating func reset() {
        stage1.reset()
        stage2.reset()
    }

    mutating func setCutoff(_ cutoffHz: Double, sampleRate: Double) {
        // Cascaded Linkwitz-Riley / Butterworth-like Q values for smooth musical roll-off
        // with a very gentle touch of analog warmth near the cutoff.
        stage1.setLowPass(cutoffHz: cutoffHz, q: 0.56, sampleRate: sampleRate)
        stage2.setLowPass(cutoffHz: cutoffHz, q: 0.92, sampleRate: sampleRate)
    }

    @inline(__always)
    mutating func process(_ input: Double) -> Double {
        stage2.process(stage1.process(input))
    }
}
