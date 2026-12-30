import Foundation
import Testing
@testable import Droner

struct DroneStatePersistenceTests {
    private func makeIsolatedStore() -> (DroneStateStore, String) {
        let suiteName = "net.kristopherjohnson.droner.tests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        return (DroneStateStore(defaults: defaults), suiteName)
    }

    @Test func storeRoundTripsAllControls() {
        let (store, suiteName) = makeIsolatedStore()
        defer { UserDefaults().removePersistentDomain(forName: suiteName) }

        #expect(store.load() == nil)

        let saved = DroneState(
            note: .fSharp,
            octave: 1,
            volume: 0.42,
            lowPassNormalized: 0.31,
            reverbLevel: 0.85,
            chorusLevel: 0.62,
            chorusSpeedNormalized: 0.18
        )
        store.save(saved)

        let loaded = store.load()
        #expect(loaded == saved)
    }

    @Test func storeClampsOutOfRangeValues() {
        let (store, suiteName) = makeIsolatedStore()
        defer { UserDefaults().removePersistentDomain(forName: suiteName) }

        let invalid = DroneState(
            note: .a,
            octave: 99,
            volume: 2.5,
            lowPassNormalized: -0.4,
            reverbLevel: 1.7,
            chorusLevel: -1.0,
            chorusSpeedNormalized: 4.0
        )
        store.save(invalid)

        let loaded = store.load()
        #expect(loaded?.octave == MusicalPitch.validOctaves.upperBound)
        #expect(loaded?.volume == 1.0)
        #expect(loaded?.lowPassNormalized == 0.0)
        #expect(loaded?.reverbLevel == 1.0)
        #expect(loaded?.chorusLevel == 0.0)
        #expect(loaded?.chorusSpeedNormalized == 1.0)
    }

    @Test @MainActor func engineSavesAndRestoresStateAcrossRelaunch() {
        let (store, suiteName) = makeIsolatedStore()
        defer { UserDefaults().removePersistentDomain(forName: suiteName) }

        // First launch: change all controls and save
        let firstEngine = DroneAudioEngine(stateStore: store)
        firstEngine.note = .dSharp
        firstEngine.octave = 1
        firstEngine.volume = 0.63
        firstEngine.lowPassNormalized = 0.44
        firstEngine.reverbLevel = 0.72
        firstEngine.chorusLevel = 0.51
        firstEngine.chorusSpeedNormalized = 0.27
        firstEngine.saveState()

        // Simulated relaunch: new engine reads from same store
        let relaunchedEngine = DroneAudioEngine(stateStore: store)
        #expect(relaunchedEngine.note == .dSharp)
        #expect(relaunchedEngine.octave == 1)
        #expect(abs(relaunchedEngine.volume - 0.63) < 1e-6)
        #expect(abs(relaunchedEngine.lowPassNormalized - 0.44) < 1e-6)
        #expect(abs(relaunchedEngine.reverbLevel - 0.72) < 1e-6)
        #expect(abs(relaunchedEngine.chorusLevel - 0.51) < 1e-6)
        #expect(abs(relaunchedEngine.chorusSpeedNormalized - 0.27) < 1e-6)
        #expect(relaunchedEngine.isPlayingTarget == false)
    }

    @Test func infoPlistEnablesBackgroundAudio() throws {
        let modes = Bundle.main.object(forInfoDictionaryKey: "UIBackgroundModes") as? [String]
        #expect(modes?.contains("audio") == true)
    }
}
