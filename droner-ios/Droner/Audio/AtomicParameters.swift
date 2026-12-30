import Foundation
import Synchronization

/// Lock-free parameter bridge between the UI thread and the real-time audio render thread.
/// All storage uses hardware atomics so the audio thread never blocks or allocates.
final class AtomicDroneParameters: Sendable {
    private let _isPlaying = Atomic<Bool>(false)
    private let _frequencyBits = Atomic<UInt32>(Float(MusicalPitch(note: .c, octave: 2).frequencyHz).bitPattern)
    private let _volumeBits = Atomic<UInt32>(Float(0.75).bitPattern)
    private let _lowPassCutoffBits = Atomic<UInt32>(Float(3200.0).bitPattern)
    private let _chorusLevelBits = Atomic<UInt32>(Float(0.35).bitPattern)
    private let _chorusSpeedBits = Atomic<UInt32>(Float(0.35).bitPattern)
    private let _currentEnvelopeBits = Atomic<UInt32>(Float(0.0).bitPattern)

    var isPlaying: Bool {
        get { _isPlaying.load(ordering: .relaxed) }
        set { _isPlaying.store(newValue, ordering: .relaxed) }
    }

    var frequencyHz: Float {
        get { Float(bitPattern: _frequencyBits.load(ordering: .relaxed)) }
        set { _frequencyBits.store(newValue.bitPattern, ordering: .relaxed) }
    }

    var volume: Float {
        get { Float(bitPattern: _volumeBits.load(ordering: .relaxed)) }
        set { _volumeBits.store(newValue.bitPattern, ordering: .relaxed) }
    }

    var lowPassCutoffHz: Float {
        get { Float(bitPattern: _lowPassCutoffBits.load(ordering: .relaxed)) }
        set { _lowPassCutoffBits.store(newValue.bitPattern, ordering: .relaxed) }
    }

    var chorusLevel: Float {
        get { Float(bitPattern: _chorusLevelBits.load(ordering: .relaxed)) }
        set { _chorusLevelBits.store(newValue.bitPattern, ordering: .relaxed) }
    }

    var chorusSpeedHz: Float {
        get { Float(bitPattern: _chorusSpeedBits.load(ordering: .relaxed)) }
        set { _chorusSpeedBits.store(newValue.bitPattern, ordering: .relaxed) }
    }

    /// Current amplitude envelope (0.0...1.0) published by the audio thread for UI feedback.
    var currentEnvelope: Float {
        get { Float(bitPattern: _currentEnvelopeBits.load(ordering: .relaxed)) }
        set { _currentEnvelopeBits.store(newValue.bitPattern, ordering: .relaxed) }
    }
}

/// Logarithmic parameter mapping helpers for musical filter and LFO controls.
enum ParameterMapping {
    static let minCutoffHz: Double = 80.0
    static let maxCutoffHz: Double = 12_000.0

    static let minChorusSpeedHz: Double = 0.05
    static let maxChorusSpeedHz: Double = 3.0

    static func normalizedToCutoffHz(_ normalized: Double) -> Double {
        let clamped = min(max(normalized, 0.0), 1.0)
        return minCutoffHz * pow(maxCutoffHz / minCutoffHz, clamped)
    }

    static func cutoffHzToNormalized(_ hz: Double) -> Double {
        let clamped = min(max(hz, minCutoffHz), maxCutoffHz)
        return log(clamped / minCutoffHz) / log(maxCutoffHz / minCutoffHz)
    }

    static func normalizedToChorusSpeedHz(_ normalized: Double) -> Double {
        let clamped = min(max(normalized, 0.0), 1.0)
        return minChorusSpeedHz * pow(maxChorusSpeedHz / minChorusSpeedHz, clamped)
    }

    static func chorusSpeedHzToNormalized(_ hz: Double) -> Double {
        let clamped = min(max(hz, minChorusSpeedHz), maxChorusSpeedHz)
        return log(clamped / minChorusSpeedHz) / log(maxChorusSpeedHz / minChorusSpeedHz)
    }
}
