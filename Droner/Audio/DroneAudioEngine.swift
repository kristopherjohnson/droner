import AVFoundation
import Foundation
import Observation
import UIKit

/// Playback lifecycle state reflected in the UI.
enum DronePlaybackState: Equatable {
    case stopped
    case fadingIn
    case playing
    case fadingOut

    var statusLabel: String {
        switch self {
        case .stopped: return "Stopped"
        case .fadingIn: return "Fading In…"
        case .playing: return "Droning"
        case .fadingOut: return "Fading Out…"
        }
    }
}

/// Manages the AVAudioEngine graph, background AVAudioSession lifecycle, state persistence,
/// and observable synthesizer controls.
@MainActor
@Observable
final class DroneAudioEngine {
    // MARK: - Observable Controls

    var note: NoteName = DroneState.default.note {
        didSet {
            syncPitch()
            scheduleSave()
        }
    }

    var octave: Int = DroneState.default.octave {
        didSet {
            let clamped = min(max(octave, MusicalPitch.validOctaves.lowerBound), MusicalPitch.validOctaves.upperBound)
            if clamped != octave {
                octave = clamped
                return
            }
            syncPitch()
            scheduleSave()
        }
    }

    /// Master output volume in `0.0...1.0`.
    var volume: Double = DroneState.default.volume {
        didSet {
            parameters.volume = Float(min(max(volume, 0.0), 1.0))
            scheduleSave()
        }
    }

    /// Normalized low-pass filter position in `0.0...1.0` (mapped logarithmically 80 Hz – 12 kHz).
    var lowPassNormalized: Double = DroneState.default.lowPassNormalized {
        didSet {
            let hz = ParameterMapping.normalizedToCutoffHz(lowPassNormalized)
            parameters.lowPassCutoffHz = Float(hz)
            scheduleSave()
        }
    }

    /// Stereo reverb wet/dry mix in `0.0...1.0`.
    var reverbLevel: Double = DroneState.default.reverbLevel {
        didSet {
            let clamped = min(max(reverbLevel, 0.0), 1.0)
            reverbNode.wetDryMix = Float(clamped * 100.0)
            scheduleSave()
        }
    }

    /// Stereo chorus wet/dry mix in `0.0...1.0`.
    var chorusLevel: Double = DroneState.default.chorusLevel {
        didSet {
            parameters.chorusLevel = Float(min(max(chorusLevel, 0.0), 1.0))
            scheduleSave()
        }
    }

    /// Normalized chorus modulation speed in `0.0...1.0` (mapped logarithmically 0.05 – 3.0 Hz).
    var chorusSpeedNormalized: Double = DroneState.default.chorusSpeedNormalized {
        didSet {
            let hz = ParameterMapping.normalizedToChorusSpeedHz(chorusSpeedNormalized)
            parameters.chorusSpeedHz = Float(hz)
            scheduleSave()
        }
    }

    // MARK: - Observable Status

    private(set) var isPlayingTarget: Bool = false
    private(set) var envelopeLevel: Double = 0.0
    private(set) var audioErrorMessage: String?

    var pitch: MusicalPitch {
        MusicalPitch(note: note, octave: octave)
    }

    var lowPassCutoffHz: Double {
        ParameterMapping.normalizedToCutoffHz(lowPassNormalized)
    }

    var chorusSpeedHz: Double {
        ParameterMapping.normalizedToChorusSpeedHz(chorusSpeedNormalized)
    }

    var currentState: DroneState {
        DroneState(
            note: note,
            octave: octave,
            volume: volume,
            lowPassNormalized: lowPassNormalized,
            reverbLevel: reverbLevel,
            chorusLevel: chorusLevel,
            chorusSpeedNormalized: chorusSpeedNormalized
        ).clamped()
    }

    var playbackState: DronePlaybackState {
        if isPlayingTarget {
            return envelopeLevel >= 0.99 ? .playing : .fadingIn
        } else {
            return envelopeLevel > 0.002 ? .fadingOut : .stopped
        }
    }

    // MARK: - Audio Graph & Persistence

    @ObservationIgnored private let engine = AVAudioEngine()
    @ObservationIgnored private let reverbNode = AVAudioUnitReverb()
    @ObservationIgnored private var sourceNode: AVAudioSourceNode?
    @ObservationIgnored private let parameters = AtomicDroneParameters()
    @ObservationIgnored private let stateStore: DroneStateStore

    @ObservationIgnored private nonisolated(unsafe) var meterTask: Task<Void, Never>?
    @ObservationIgnored private nonisolated(unsafe) var tailShutdownTask: Task<Void, Never>?
    @ObservationIgnored private nonisolated(unsafe) var saveDebounceTask: Task<Void, Never>?
    @ObservationIgnored private nonisolated(unsafe) var observers: [NSObjectProtocol] = []
    @ObservationIgnored private var isGraphConfigured = false

    init(stateStore: DroneStateStore = DroneStateStore()) {
        self.stateStore = stateStore

        let restored = stateStore.load() ?? .default
        self.note = restored.note
        self.octave = restored.octave
        self.volume = restored.volume
        self.lowPassNormalized = restored.lowPassNormalized
        self.reverbLevel = restored.reverbLevel
        self.chorusLevel = restored.chorusLevel
        self.chorusSpeedNormalized = restored.chorusSpeedNormalized

        syncAllParameters()
        buildAudioGraph()
        registerNotifications()
        startMeteringLoop()
    }

    deinit {
        meterTask?.cancel()
        tailShutdownTask?.cancel()
        saveDebounceTask?.cancel()
        for observer in observers {
            NotificationCenter.default.removeObserver(observer)
        }
    }

    // MARK: - State Persistence

    /// Immediately persists all current control settings to disk.
    func saveState() {
        saveDebounceTask?.cancel()
        saveDebounceTask = nil
        stateStore.save(currentState)
    }

    private func scheduleSave() {
        saveDebounceTask?.cancel()
        saveDebounceTask = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(150))
            guard !Task.isCancelled, let self else { return }
            self.stateStore.save(self.currentState)
        }
    }

    // MARK: - Transport Actions

    func start() {
        tailShutdownTask?.cancel()
        tailShutdownTask = nil
        audioErrorMessage = nil

        isPlayingTarget = true
        parameters.isPlaying = true

        Task { [weak self] in
            let sessionError = await Self.activateAudioSessionOffMainThread()
            guard let self, self.isPlayingTarget else { return }
            if let sessionError {
                self.audioErrorMessage = "Audio session warning: \(sessionError)"
            }
            self.startEngineIfNeeded()
        }
    }

    func stop() {
        isPlayingTarget = false
        parameters.isPlaying = false

        // Keep the engine running through the 2.5s fade-out plus ~3.5s for the cathedral reverb tail
        // to decay naturally into silence before suspending the engine and releasing the audio session.
        tailShutdownTask?.cancel()
        tailShutdownTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(CelloDroneDSP.fadeDurationSeconds + 3.5))
            guard !Task.isCancelled, let self, !self.isPlayingTarget else { return }
            if self.engine.isRunning {
                self.engine.pause()
            }
            await Self.deactivateAudioSessionOffMainThread()
        }
    }

    private func startEngineIfNeeded() {
        if !isGraphConfigured {
            buildAudioGraph()
        }

        if !engine.isRunning {
            do {
                try engine.start()
            } catch {
                // Rebuild graph once if hardware format changed while stopped
                rebuildAudioGraph()
                do {
                    try engine.start()
                } catch {
                    isPlayingTarget = false
                    parameters.isPlaying = false
                    audioErrorMessage = "Unable to start audio engine: \(error.localizedDescription)"
                }
            }
        }
    }

    // MARK: - Private Setup

    private func syncPitch() {
        parameters.frequencyHz = Float(pitch.frequencyHz)
    }

    private func syncAllParameters() {
        parameters.isPlaying = isPlayingTarget
        parameters.frequencyHz = Float(pitch.frequencyHz)
        parameters.volume = Float(volume)
        parameters.lowPassCutoffHz = Float(lowPassCutoffHz)
        parameters.chorusLevel = Float(chorusLevel)
        parameters.chorusSpeedHz = Float(chorusSpeedHz)
        reverbNode.loadFactoryPreset(.cathedral)
        reverbNode.wetDryMix = Float(reverbLevel * 100.0)
    }

    private nonisolated static func activateAudioSessionOffMainThread() async -> String? {
        await Task.detached(priority: .userInitiated) {
            let session = AVAudioSession.sharedInstance()
            do {
                try session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
                try session.setPreferredIOBufferDuration(0.01)
                try session.setActive(true)
                return nil
            } catch {
                return error.localizedDescription
            }
        }.value
    }

    private nonisolated static func deactivateAudioSessionOffMainThread() async {
        await Task.detached(priority: .utility) {
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }.value
    }

    private func buildAudioGraph() {
        let outputFormat = engine.outputNode.inputFormat(forBus: 0)
        let sampleRate = outputFormat.sampleRate > 0 ? outputFormat.sampleRate : 48_000.0

        guard let stereoFormat = AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: 2) else {
            return
        }

        let dsp = CelloDroneDSP(
            sampleRate: sampleRate,
            initialFrequencyHz: pitch.frequencyHz,
            initialVolume: volume,
            initialCutoffHz: lowPassCutoffHz,
            initialChorusLevel: chorusLevel,
            initialChorusSpeedHz: chorusSpeedHz
        )

        let node = Self.makeSourceNode(format: stereoFormat, dsp: dsp, parameters: parameters)

        sourceNode = node
        engine.attach(node)
        engine.attach(reverbNode)

        reverbNode.loadFactoryPreset(.cathedral)
        reverbNode.wetDryMix = Float(reverbLevel * 100.0)

        engine.connect(node, to: reverbNode, format: stereoFormat)
        engine.connect(reverbNode, to: engine.mainMixerNode, format: stereoFormat)
        engine.prepare()
        isGraphConfigured = true
    }

    /// Constructed in a `nonisolated` static context so Swift 6 does not infer `@MainActor`
    /// isolation on the Objective-C `AVAudioSourceNodeRenderBlock`, which CoreAudio invokes
    /// on its real-time audio IO thread.
    nonisolated static func makeSourceNode(
        format: AVAudioFormat,
        dsp: CelloDroneDSP,
        parameters: AtomicDroneParameters
    ) -> AVAudioSourceNode {
        AVAudioSourceNode(format: format) { _, _, frameCount, audioBufferList -> OSStatus in
            let ablPointer = UnsafeMutableAudioBufferListPointer(audioBufferList)
            let count = Int(frameCount)

            if ablPointer.count >= 2,
               let leftData = ablPointer[0].mData?.assumingMemoryBound(to: Float.self),
               let rightData = ablPointer[1].mData?.assumingMemoryBound(to: Float.self) {
                dsp.render(left: leftData, right: rightData, frameCount: count, parameters: parameters)
            } else if ablPointer.count == 1,
                      let monoData = ablPointer[0].mData?.assumingMemoryBound(to: Float.self) {
                dsp.render(left: monoData, right: monoData, frameCount: count, parameters: parameters)
            }

            return noErr
        }
    }

    private func rebuildAudioGraph() {
        engine.stop()
        if let existing = sourceNode {
            engine.detach(existing)
            sourceNode = nil
        }
        if reverbNode.engine != nil {
            engine.detach(reverbNode)
        }
        isGraphConfigured = false
        buildAudioGraph()
    }

    private func registerNotifications() {
        let center = NotificationCenter.default

        let interruptionObserver = center.addObserver(
            forName: AVAudioSession.interruptionNotification,
            object: AVAudioSession.sharedInstance(),
            queue: .main
        ) { [weak self] notification in
            let typeValue = notification.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            let optionsValue = notification.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt
            Task { @MainActor [weak self] in
                self?.handleInterruption(typeValue: typeValue, optionsValue: optionsValue)
            }
        }

        let mediaResetObserver = center.addObserver(
            forName: AVAudioSession.mediaServicesWereResetNotification,
            object: AVAudioSession.sharedInstance(),
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.handleMediaServicesReset()
            }
        }

        let configChangeObserver = center.addObserver(
            forName: .AVAudioEngineConfigurationChange,
            object: engine,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.handleConfigurationChange()
            }
        }

        let terminateObserver = center.addObserver(
            forName: UIApplication.willTerminateNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated {
                self?.saveState()
            }
        }

        observers.append(contentsOf: [
            interruptionObserver,
            mediaResetObserver,
            configChangeObserver,
            terminateObserver
        ])
    }

    private func handleInterruption(typeValue: UInt?, optionsValue: UInt?) {
        guard let typeValue,
              let type = AVAudioSession.InterruptionType(rawValue: typeValue) else { return }

        switch type {
        case .began:
            if engine.isRunning {
                engine.pause()
            }
        case .ended:
            let options = AVAudioSession.InterruptionOptions(rawValue: optionsValue ?? 0)
            if options.contains(.shouldResume) && isPlayingTarget {
                Task { [weak self] in
                    _ = await Self.activateAudioSessionOffMainThread()
                    guard let self, self.isPlayingTarget else { return }
                    self.startEngineIfNeeded()
                }
            }
        @unknown default:
            break
        }
    }

    private func handleMediaServicesReset() {
        let shouldResume = isPlayingTarget
        rebuildAudioGraph()
        if shouldResume {
            Task { [weak self] in
                _ = await Self.activateAudioSessionOffMainThread()
                guard let self, self.isPlayingTarget else { return }
                self.startEngineIfNeeded()
            }
        }
    }

    private func handleConfigurationChange() {
        let shouldResume = isPlayingTarget
        rebuildAudioGraph()
        if shouldResume {
            try? engine.start()
        }
    }

    private func startMeteringLoop() {
        meterTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(50))
                guard let self else { break }
                let level = Double(self.parameters.currentEnvelope)
                if abs(self.envelopeLevel - level) > 0.001 {
                    self.envelopeLevel = level
                }
            }
        }
    }
}
