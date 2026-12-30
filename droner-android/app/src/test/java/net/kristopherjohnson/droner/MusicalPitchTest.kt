package net.kristopherjohnson.droner

import net.kristopherjohnson.droner.audio.ParameterMapping
import net.kristopherjohnson.droner.model.MusicalPitch
import net.kristopherjohnson.droner.model.NoteName
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicalPitchTest {

    @Test
    fun standardMidiOctaveNumbers() {
        assertEquals(60, MusicalPitch(NoteName.C, 4).midiNote)
        assertEquals(69, MusicalPitch(NoteName.A, 4).midiNote)
        assertEquals(36, MusicalPitch(NoteName.C, 2).midiNote)
        assertEquals(12, MusicalPitch(NoteName.C, 0).midiNote)
        assertEquals(83, MusicalPitch(NoteName.B, 5).midiNote)
    }

    @Test
    fun equalTemperamentFrequencies() {
        val a4 = MusicalPitch(NoteName.A, 4).frequencyHz
        assertEquals(440.0, a4, 0.001)

        // Cello open C2 string (~65.406 Hz)
        val c2 = MusicalPitch(NoteName.C, 2).frequencyHz
        assertEquals(65.406, c2, 0.01)

        // One octave down is half the frequency
        val c1 = MusicalPitch(NoteName.C, 1).frequencyHz
        assertEquals(c2 / 2.0, c1, 0.001)
    }

    @Test
    fun twelveChromaticNotesExist() {
        assertEquals(12, NoteName.entries.size)
        assertEquals(
            listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"),
            NoteName.entries.map { it.symbol }
        )
    }

    @Test
    fun logarithmicMappingsRoundTrip() {
        for (normalized in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) {
            val cutoff = ParameterMapping.normalizedToCutoffHz(normalized)
            val roundTripCutoff = ParameterMapping.cutoffHzToNormalized(cutoff)
            assertEquals(normalized, roundTripCutoff, 1e-6)

            val speed = ParameterMapping.normalizedToChorusSpeedHz(normalized)
            val roundTripSpeed = ParameterMapping.chorusSpeedHzToNormalized(speed)
            assertEquals(normalized, roundTripSpeed, 1e-6)
        }
    }
}
