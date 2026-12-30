import Foundation

/// Serializable snapshot of all user-adjustable drone controls.
struct DroneState: Codable, Equatable, Sendable {
    var note: NoteName
    var octave: Int
    var volume: Double
    var lowPassNormalized: Double
    var reverbLevel: Double
    var chorusLevel: Double
    var chorusSpeedNormalized: Double

    static let `default` = DroneState(
        note: .c,
        octave: 2,
        volume: 0.75,
        lowPassNormalized: ParameterMapping.cutoffHzToNormalized(3200.0),
        reverbLevel: 0.45,
        chorusLevel: 0.35,
        chorusSpeedNormalized: ParameterMapping.chorusSpeedHzToNormalized(0.35)
    )

    /// Returns a copy with all numeric fields clamped to valid bounds.
    func clamped() -> DroneState {
        DroneState(
            note: note,
            octave: min(max(octave, MusicalPitch.validOctaves.lowerBound), MusicalPitch.validOctaves.upperBound),
            volume: min(max(volume, 0.0), 1.0),
            lowPassNormalized: min(max(lowPassNormalized, 0.0), 1.0),
            reverbLevel: min(max(reverbLevel, 0.0), 1.0),
            chorusLevel: min(max(chorusLevel, 0.0), 1.0),
            chorusSpeedNormalized: min(max(chorusSpeedNormalized, 0.0), 1.0)
        )
    }
}

/// Persists and restores `DroneState` using `UserDefaults`.
final class DroneStateStore: @unchecked Sendable {
    private let defaults: UserDefaults
    private let key: String

    init(defaults: UserDefaults = .standard, key: String = "net.kristopherjohnson.droner.savedState.v1") {
        self.defaults = defaults
        self.key = key
    }

    func load() -> DroneState? {
        guard let data = defaults.data(forKey: key) else { return nil }
        guard let decoded = try? JSONDecoder().decode(DroneState.self, from: data) else {
            return nil
        }
        return decoded.clamped()
    }

    func save(_ state: DroneState) {
        let sanitized = state.clamped()
        if let data = try? JSONEncoder().encode(sanitized) {
            defaults.set(data, forKey: key)
        }
    }

    func clear() {
        defaults.removeObject(forKey: key)
    }
}
