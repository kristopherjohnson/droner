package net.kristopherjohnson.droner.model

import java.util.Locale
import kotlin.math.pow

/** Chromatic pitch classes from C through B. */
enum class NoteName(
    val semitone: Int,
    val symbol: String,
    val isAccidental: Boolean
) {
    C(0, "C", false),
    C_SHARP(1, "C#", true),
    D(2, "D", false),
    D_SHARP(3, "D#", true),
    E(4, "E", false),
    F(5, "F", false),
    F_SHARP(6, "F#", true),
    G(7, "G", false),
    G_SHARP(8, "G#", true),
    A(9, "A", false),
    A_SHARP(10, "A#", true),
    B(11, "B", false);

    companion object {
        fun fromSemitone(semitone: Int): NoteName =
            entries.firstOrNull { it.semitone == semitone } ?: C
    }
}

/**
 * Musical pitch using standard MIDI octave numbering (Middle C = C4 = MIDI 60).
 * Cello's lowest open string is C2 (MIDI 36, 65.41 Hz).
 */
data class MusicalPitch(
    val note: NoteName = NoteName.C,
    val octave: Int = 2
) {
    val clampedOctave: Int = octave.coerceIn(VALID_OCTAVES)

    /** MIDI note number where C4 = 60, A4 = 69, C2 = 36, C0 = 12. */
    val midiNote: Int
        get() = (clampedOctave + 1) * 12 + note.semitone

    /** Equal-temperament frequency in Hz referenced to A4 = 440 Hz. */
    val frequencyHz: Double
        get() = 440.0 * 2.0.pow((midiNote - 69) / 12.0)

    /** Display name such as "C2" or "F#1". */
    val displayName: String
        get() = "${note.symbol}$clampedOctave"

    /** Formatted frequency string (e.g. "65.41 Hz" or "130.8 Hz"). */
    val formattedFrequency: String
        get() = if (frequencyHz >= 100.0) {
            String.format(Locale.US, "%.1f Hz", frequencyHz)
        } else {
            String.format(Locale.US, "%.2f Hz", frequencyHz)
        }

    companion object {
        val VALID_OCTAVES: IntRange = 0..5
    }
}
