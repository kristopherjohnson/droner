import Foundation

/// True-stereo modulated delay-line chorus with quadrature LFOs.
/// Pre-allocates its ring buffer on init so `process(...)` performs zero allocations.
final class StereoChorus {
    private let sampleRate: Double
    private let bufferSize: Int
    private let bufferMask: Int
    private let buffer: UnsafeMutablePointer<Double>
    private var writeIndex: Int = 0

    // Two stereo voices with quadrature phase offsets create lush, wide ambient movement
    // without comb-filter hollowing.
    private var lfoPhase1: Double = 0.0
    private var lfoPhase2: Double = 0.25

    init(sampleRate: Double) {
        self.sampleRate = sampleRate
        // Power-of-two buffer supporting up to ~90 ms of delay at 96 kHz
        let requiredSamples = Int(ceil(sampleRate * 0.1))
        var size = 1024
        while size < requiredSamples {
            size <<= 1
        }
        self.bufferSize = size
        self.bufferMask = size - 1
        self.buffer = UnsafeMutablePointer<Double>.allocate(capacity: size)
        self.buffer.initialize(repeating: 0.0, count: size)
    }

    deinit {
        buffer.deinitialize(count: bufferSize)
        buffer.deallocate()
    }

    func reset() {
        buffer.initialize(repeating: 0.0, count: bufferSize)
        writeIndex = 0
        lfoPhase1 = 0.0
        lfoPhase2 = 0.25
    }

    @inline(__always)
    private func readInterpolated(delaySamples: Double) -> Double {
        let clampedDelay = min(max(delaySamples, 1.0), Double(bufferSize - 2))
        let readPos = Double(writeIndex) - clampedDelay
        let floorPos = floor(readPos)
        let frac = readPos - floorPos

        let idx0 = Int(floorPos) & bufferMask
        let idx1 = (idx0 + 1) & bufferMask

        let s0 = buffer[idx0]
        let s1 = buffer[idx1]
        return s0 + frac * (s1 - s0)
    }

    /// Processes a mono cello signal into a wide stereo pair with chorus mix and speed.
    /// - Parameters:
    ///   - input: Mono input sample.
    ///   - mix: Wet/dry mix in `0.0...1.0`.
    ///   - speedHz: Modulation LFO frequency in Hz (e.g., `0.05...3.0`).
    /// - Returns: Stereo `(left, right)` output pair.
    @inline(__always)
    func process(input: Double, mix: Double, speedHz: Double) -> (Double, Double) {
        buffer[writeIndex] = input

        let clampedSpeed = min(max(speedHz, 0.01), 10.0)
        let phaseInc1 = clampedSpeed / sampleRate
        // Second voice runs slightly detuned in rate for non-repeating organic shimmer
        let phaseInc2 = (clampedSpeed * 1.17) / sampleRate

        lfoPhase1 += phaseInc1
        if lfoPhase1 >= 1.0 { lfoPhase1 -= 1.0 }

        lfoPhase2 += phaseInc2
        if lfoPhase2 >= 1.0 { lfoPhase2 -= 1.0 }

        let twoPi = 2.0 * Double.pi
        let sin1 = sin(lfoPhase1 * twoPi)
        let cos1 = cos(lfoPhase1 * twoPi)
        let sin2 = sin(lfoPhase2 * twoPi)
        let cos2 = cos(lfoPhase2 * twoPi)

        // Base delays ~12–22 ms with ~3–4.5 ms modulation depth — rich ensemble cello chorus
        let delayL1 = (0.013 + 0.0038 * sin1) * sampleRate
        let delayL2 = (0.021 + 0.0032 * cos2) * sampleRate
        let delayR1 = (0.015 + 0.0038 * cos1) * sampleRate
        let delayR2 = (0.023 + 0.0032 * sin2) * sampleRate

        let wetL = 0.5 * (readInterpolated(delaySamples: delayL1) + readInterpolated(delaySamples: delayL2))
        let wetR = 0.5 * (readInterpolated(delaySamples: delayR1) + readInterpolated(delaySamples: delayR2))

        writeIndex = (writeIndex + 1) & bufferMask

        let clampedMix = min(max(mix, 0.0), 1.0)
        // Constant-power-like blend keeping dry center solid while adding wide stereo chorusing
        let dryGain = 1.0 - 0.35 * clampedMix
        let wetGain = 0.85 * clampedMix

        let outL = dryGain * input + wetGain * wetL
        let outR = dryGain * input + wetGain * wetR
        return (outL, outR)
    }
}
