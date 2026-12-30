import SwiftUI

struct PitchControlView: View {
    @Binding var selectedNote: NoteName
    @Binding var selectedOctave: Int

    private var pitch: MusicalPitch {
        MusicalPitch(note: selectedNote, octave: selectedOctave)
    }

    private let noteColumns = Array(repeating: GridItem(.flexible(), spacing: 8), count: 6)

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            // Header & live pitch readout
            HStack(alignment: .firstTextBaseline) {
                Text("PITCH")
                    .font(.caption.weight(.semibold))
                    .tracking(1.4)
                    .foregroundStyle(DronerTheme.secondaryText)

                Spacer()

                HStack(spacing: 10) {
                    Text(pitch.displayName)
                        .font(.title3.weight(.bold).monospacedDigit())
                        .foregroundStyle(DronerTheme.accentGlow)

                    Text("MIDI \(pitch.midiNote)")
                        .font(.caption.monospacedDigit().weight(.medium))
                        .foregroundStyle(DronerTheme.secondaryText)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Capsule().fill(Color.white.opacity(0.07)))

                    Text(pitch.formattedFrequency)
                        .font(.caption.monospacedDigit().weight(.medium))
                        .foregroundStyle(DronerTheme.secondaryText)
                }
            }

            // 12-note chromatic grid
            VStack(alignment: .leading, spacing: 8) {
                Text("Note")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(DronerTheme.secondaryText)

                LazyVGrid(columns: noteColumns, spacing: 8) {
                    ForEach(NoteName.allCases) { note in
                        let isSelected = note == selectedNote
                        Button {
                            selectedNote = note
                        } label: {
                            Text(note.symbol)
                                .font(.callout.weight(isSelected ? .bold : .semibold))
                                .frame(maxWidth: .infinity)
                                .frame(height: 44)
                                .background(
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .fill(
                                            isSelected
                                                ? DronerTheme.accent
                                                : (note.isAccidental ? DronerTheme.accidentalKey : DronerTheme.surfaceElevated)
                                        )
                                )
                                .overlay(
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .stroke(
                                            isSelected ? DronerTheme.accentGlow : DronerTheme.border,
                                            lineWidth: isSelected ? 1.5 : 1
                                        )
                                )
                                .foregroundStyle(isSelected ? Color.black : Color.white.opacity(note.isAccidental ? 0.78 : 0.95))
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(isSelected ? .isSelected : [])
                    }
                }
                .sensoryFeedback(.selection, trigger: selectedNote)
            }

            // MIDI Octave selector
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("MIDI Octave")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(DronerTheme.secondaryText)
                    Spacer()
                    Text("Cello range: Oct 1–3")
                        .font(.caption2)
                        .foregroundStyle(DronerTheme.secondaryText.opacity(0.75))
                }

                HStack(spacing: 8) {
                    ForEach(MusicalPitch.validOctaves, id: \.self) { octave in
                        let isSelected = octave == selectedOctave
                        Button {
                            selectedOctave = octave
                        } label: {
                            VStack(spacing: 1) {
                                Text("\(octave)")
                                    .font(.callout.weight(isSelected ? .bold : .semibold).monospacedDigit())
                                Text("C\(octave)")
                                    .font(.system(size: 10, weight: .medium))
                                    .opacity(isSelected ? 0.75 : 0.5)
                            }
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .fill(isSelected ? DronerTheme.accent : DronerTheme.surfaceElevated)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .stroke(
                                        isSelected ? DronerTheme.accentGlow : DronerTheme.border,
                                        lineWidth: isSelected ? 1.5 : 1
                                    )
                            )
                            .foregroundStyle(isSelected ? Color.black : Color.white.opacity(0.9))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Octave \(octave)")
                        .accessibilityAddTraits(isSelected ? .isSelected : [])
                    }
                }
                .sensoryFeedback(.selection, trigger: selectedOctave)
            }
        }
        .padding(16)
        .background(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(DronerTheme.surface)
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .stroke(DronerTheme.border, lineWidth: 1)
                )
        )
    }
}
