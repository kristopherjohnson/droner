import Foundation

/// Chromatic pitch classes from C through B.
enum NoteName: Int, CaseIterable, Identifiable, Codable, Sendable {
    case c = 0
    case cSharp = 1
    case d = 2
    case dSharp = 3
    case e = 4
    case f = 5
    case fSharp = 6
    case g = 7
    case gSharp = 8
    case a = 9
    case aSharp = 10
    case b = 11

    var id: Int { rawValue }

    var symbol: String {
        switch self {
        case .c: return "C"
        case .cSharp: return "C#"
        case .d: return "D"
        case .dSharp: return "D#"
        case .e: return "E"
        case .f: return "F"
        case .fSharp: return "F#"
        case .g: return "G"
        case .gSharp: return "G#"
        case .a: return "A"
        case .aSharp: return "A#"
        case .b: return "B"
        }
    }

    var isAccidental: Bool {
        switch self {
        case .cSharp, .dSharp, .fSharp, .gSharp, .aSharp:
            return true
        default:
            return false
        }
    }
}

/// Represents a musical pitch using standard MIDI octave numbering (Middle C = C4 = MIDI 60).
struct MusicalPitch: Equatable, Hashable, Sendable {
    /// Supported MIDI octaves (0 = C0 16.35 Hz through 5 = B5 987.77 Hz).
    /// Cello's lowest open string is C2 (MIDI 36, 65.41 Hz).
    static let validOctaves: ClosedRange<Int> = 0...5

    var note: NoteName
    var octave: Int

    init(note: NoteName = .c, octave: Int = 2) {
        self.note = note
        self.octave = min(max(octave, Self.validOctaves.lowerBound), Self.validOctaves.upperBound)
    }

    /// MIDI note number where C4 = 60, A4 = 69, C2 = 36, C0 = 12.
    var midiNote: Int {
        (octave + 1) * 12 + note.rawValue
    }

    /// Equal-temperament frequency in Hz referenced to A4 = 440 Hz.
    var frequencyHz: Double {
        440.0 * pow(2.0, Double(midiNote - 69) / 12.0)
    }

    /// Display name such as "C2" or "F#1".
    var displayName: String {
        "\(note.symbol)\(octave)"
    }

    /// Formatted frequency string (e.g. "65.4 Hz").
    var formattedFrequency: String {
        if frequencyHz >= 100.0 {
            return String(format: "%.1f Hz", frequencyHz)
        } else {
            return String(format: "%.2f Hz", frequencyHz)
        }
    }
}
