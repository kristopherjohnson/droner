import AVFoundation
import Foundation
import Testing
@testable import Droner

struct CelloDroneDSPTests {
    private let sampleRate = 48_000.0

    private func rms(_ samples: [Float]) -> Double {
        guard !samples.isEmpty else { return 0.0 }
        let sumSq = samples.reduce(0.0) { $0 + Double($1) * Double($1) }
        return sqrt(sumSq / Double(samples.count))
    }

    /// Rough high-frequency energy metric via first-difference RMS (approximates derivative / HF content).
    private func highFrequencyEnergy(_ samples: [Float]) -> Double {
        guard samples.count > 1 else { return 0.0 }
        var sumSq = 0.0
        for i in 1..<samples.count {
            let diff = Double(samples[i] - samples[i - 1])
            sumSq += diff * diff
        }
        return sqrt(sumSq / Double(samples.count - 1))
    }

    @Test func stoppedEngineProducesSilence() {
        let dsp = CelloDroneDSP(sampleRate: sampleRate)
        let count = 2048
        var left = [Float](repeating: 1.0, count: count)
        var right = [Float](repeating: 1.0, count: count)

        dsp.render(
            left: &left,
            right: &right,
            frameCount: count,
            isPlaying: false,
            targetFrequencyHz: 65.41,
            targetVolume: 0.8,
            targetCutoffHz: 3200.0,
            targetChorusLevel: 0.4,
            targetChorusSpeedHz: 0.35
        )

        #expect(rms(left) == 0.0)
        #expect(rms(right) == 0.0)
        #expect(dsp.currentEnvelope == 0.0)
    }

    @Test func fadeInAndFadeOutSpanMultipleSeconds() {
        let dsp = CelloDroneDSP(sampleRate: sampleRate)
        let halfSecond = Int(sampleRate * 0.5)
        var left = [Float](repeating: 0, count: halfSecond)
        var right = [Float](repeating: 0, count: halfSecond)

        // After 0.5s of a 2.5s fade-in, envelope should be rising gently but well below 1.0
        dsp.render(
            left: &left, right: &right, frameCount: halfSecond,
            isPlaying: true, targetFrequencyHz: 65.41, targetVolume: 0.8,
            targetCutoffHz: 3200.0, targetChorusLevel: 0.3, targetChorusSpeedHz: 0.3
        )
        let envAtHalfSecond = dsp.currentEnvelope
        #expect(envAtHalfSecond > 0.005)
        #expect(envAtHalfSecond < 0.35)

        // Render another 2.5s so fade-in reaches 1.0
        let remaining = Int(sampleRate * 2.5)
        var leftFull = [Float](repeating: 0, count: remaining)
        var rightFull = [Float](repeating: 0, count: remaining)
        dsp.render(
            left: &leftFull, right: &rightFull, frameCount: remaining,
            isPlaying: true, targetFrequencyHz: 65.41, targetVolume: 0.8,
            targetCutoffHz: 3200.0, targetChorusLevel: 0.3, targetChorusSpeedHz: 0.3
        )
        #expect(abs(dsp.currentEnvelope - 1.0) < 1e-6)
        #expect(rms(Array(leftFull.suffix(4096))) > 0.05)

        // Now trigger stop and check mid-fade (1.0s into 2.5s fade-out)
        let oneSecond = Int(sampleRate)
        var leftFadeOut = [Float](repeating: 0, count: oneSecond)
        var rightFadeOut = [Float](repeating: 0, count: oneSecond)
        dsp.render(
            left: &leftFadeOut, right: &rightFadeOut, frameCount: oneSecond,
            isPlaying: false, targetFrequencyHz: 65.41, targetVolume: 0.8,
            targetCutoffHz: 3200.0, targetChorusLevel: 0.3, targetChorusSpeedHz: 0.3
        )
        #expect(dsp.currentEnvelope > 0.1)
        #expect(dsp.currentEnvelope < 0.9)

        // After another 2.0s (total 3.0s > 2.5s fade duration), output reaches exact silence
        let twoSeconds = Int(sampleRate * 2.0)
        var leftEnd = [Float](repeating: 0, count: twoSeconds)
        var rightEnd = [Float](repeating: 0, count: twoSeconds)
        dsp.render(
            left: &leftEnd, right: &rightEnd, frameCount: twoSeconds,
            isPlaying: false, targetFrequencyHz: 65.41, targetVolume: 0.8,
            targetCutoffHz: 3200.0, targetChorusLevel: 0.3, targetChorusSpeedHz: 0.3
        )
        #expect(dsp.currentEnvelope == 0.0)
        #expect(rms(Array(leftEnd.suffix(1024))) == 0.0)
    }

    @Test func lowPassFilterAttenuatesHighHarmonics() {
        let warmup = Int(sampleRate * 3.0)
        let measure = 16_384

        func renderAtCutoff(_ cutoffHz: Double) -> [Float] {
            let dsp = CelloDroneDSP(sampleRate: sampleRate, initialCutoffHz: cutoffHz)
            var warmL = [Float](repeating: 0, count: warmup)
            var warmR = [Float](repeating: 0, count: warmup)
            dsp.render(
                left: &warmL, right: &warmR, frameCount: warmup,
                isPlaying: true, targetFrequencyHz: 130.81, targetVolume: 0.8,
                targetCutoffHz: cutoffHz, targetChorusLevel: 0.0, targetChorusSpeedHz: 0.3
            )

            var measL = [Float](repeating: 0, count: measure)
            var measR = [Float](repeating: 0, count: measure)
            dsp.render(
                left: &measL, right: &measR, frameCount: measure,
                isPlaying: true, targetFrequencyHz: 130.81, targetVolume: 0.8,
                targetCutoffHz: cutoffHz, targetChorusLevel: 0.0, targetChorusSpeedHz: 0.3
            )
            return measL
        }

        let darkSignal = renderAtCutoff(180.0)
        let brightSignal = renderAtCutoff(6000.0)

        let darkHF = highFrequencyEnergy(darkSignal)
        let brightHF = highFrequencyEnergy(brightSignal)

        #expect(brightHF > darkHF * 2.5)
    }

    @Test func chorusCreatesStereoWidth() {
        let dsp = CelloDroneDSP(sampleRate: sampleRate)
        let frames = Int(sampleRate * 3.0)
        var left = [Float](repeating: 0, count: frames)
        var right = [Float](repeating: 0, count: frames)

        dsp.render(
            left: &left, right: &right, frameCount: frames,
            isPlaying: true, targetFrequencyHz: 65.41, targetVolume: 0.8,
            targetCutoffHz: 3200.0, targetChorusLevel: 0.8, targetChorusSpeedHz: 0.6
        )

        let tailL = Array(left.suffix(8192))
        let tailR = Array(right.suffix(8192))
        let stereoDiff = zip(tailL, tailR).map { $0 - $1 }

        #expect(rms(stereoDiff) > 0.01)
    }

    @Test func allOctavesRenderFiniteBoundedAudio() {
        let frames = Int(sampleRate * 0.25)
        var left = [Float](repeating: 0, count: frames)
        var right = [Float](repeating: 0, count: frames)

        for octave in MusicalPitch.validOctaves {
            let pitch = MusicalPitch(note: .c, octave: octave)
            let dsp = CelloDroneDSP(sampleRate: sampleRate, initialFrequencyHz: pitch.frequencyHz)
            dsp.render(
                left: &left, right: &right, frameCount: frames,
                isPlaying: true, targetFrequencyHz: pitch.frequencyHz, targetVolume: 1.0,
                targetCutoffHz: 12_000.0, targetChorusLevel: 1.0, targetChorusSpeedHz: 3.0
            )
            for sample in left {
                #expect(sample.isFinite)
                #expect(abs(sample) <= 1.0)
            }
            for sample in right {
                #expect(sample.isFinite)
                #expect(abs(sample) <= 1.0)
            }
        }
    }

    @Test func sourceNodeRendersSafelyOffMainThread() async throws {
        // Exercises the AVAudioSourceNode render block from a non-main thread to ensure
        // Swift 6 does not assert MainActor isolation on CoreAudio's IO thread.
        let renderedRMS: Double = try await Task.detached(priority: .userInitiated) {
            let format = AVAudioFormat(standardFormatWithSampleRate: 48_000, channels: 2)!
            let dsp = CelloDroneDSP(sampleRate: 48_000)
            let params = AtomicDroneParameters()
            params.isPlaying = true
            params.volume = 0.8

            let engine = AVAudioEngine()
            let source = DroneAudioEngine.makeSourceNode(format: format, dsp: dsp, parameters: params)
            engine.attach(source)
            engine.connect(source, to: engine.mainMixerNode, format: format)

            try engine.enableManualRenderingMode(.offline, format: format, maximumFrameCount: 4096)
            try engine.start()

            let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 4096)!
            var lastRMS = 0.0
            // Render ~1.0s so the 2.5s fade-in envelope is clearly audible
            for _ in 0..<12 {
                let status = try engine.renderOffline(4096, to: buffer)
                if status == .success, let ch0 = buffer.floatChannelData?[0] {
                    let count = Int(buffer.frameLength)
                    var sumSq = 0.0
                    for i in 0..<count {
                        let s = Double(ch0[i])
                        sumSq += s * s
                    }
                    lastRMS = sqrt(sumSq / Double(max(count, 1)))
                }
            }
            engine.stop()
            return lastRMS
        }.value

        #expect(renderedRMS > 0.001)
    }
}
