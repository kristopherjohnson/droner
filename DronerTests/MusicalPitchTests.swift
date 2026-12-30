import Testing
@testable import Droner

struct MusicalPitchTests {
    @Test func standardMidiOctaveNumbers() {
        #expect(MusicalPitch(note: .c, octave: 4).midiNote == 60)
        #expect(MusicalPitch(note: .a, octave: 4).midiNote == 69)
        #expect(MusicalPitch(note: .c, octave: 2).midiNote == 36)
        #expect(MusicalPitch(note: .c, octave: 0).midiNote == 12)
        #expect(MusicalPitch(note: .b, octave: 5).midiNote == 83)
    }

    @Test func equalTemperamentFrequencies() {
        let a4 = MusicalPitch(note: .a, octave: 4).frequencyHz
        #expect(abs(a4 - 440.0) < 0.001)

        // Cello open C2 string (~65.406 Hz)
        let c2 = MusicalPitch(note: .c, octave: 2).frequencyHz
        #expect(abs(c2 - 65.406) < 0.01)

        // One octave down is half the frequency
        let c1 = MusicalPitch(note: .c, octave: 1).frequencyHz
        #expect(abs(c1 - c2 / 2.0) < 0.001)
    }

    @Test func twelveChromaticNotesExist() {
        #expect(NoteName.allCases.count == 12)
        #expect(NoteName.allCases.map(\.symbol) == [
            "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
        ])
    }

    @Test func logarithmicMappingsRoundTrip() {
        for normalized in [0.0, 0.25, 0.5, 0.75, 1.0] {
            let cutoff = ParameterMapping.normalizedToCutoffHz(normalized)
            let roundTripCutoff = ParameterMapping.cutoffHzToNormalized(cutoff)
            #expect(abs(roundTripCutoff - normalized) < 1e-6)

            let speed = ParameterMapping.normalizedToChorusSpeedHz(normalized)
            let roundTripSpeed = ParameterMapping.chorusSpeedHzToNormalized(speed)
            #expect(abs(roundTripSpeed - normalized) < 1e-6)
        }
    }
}
