import SwiftUI

struct ContentView: View {
    @Bindable var engine: DroneAudioEngine
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    var body: some View {
        ZStack {
            DronerTheme.background
                .ignoresSafeArea()

            // Subtle warm ambient glow behind the console proportional to drone level
            RadialGradient(
                colors: [
                    DronerTheme.accent.opacity(0.18 * engine.envelopeLevel),
                    Color.clear
                ],
                center: .top,
                startRadius: 20,
                endRadius: 520
            )
            .ignoresSafeArea()
            .animation(.easeOut(duration: 0.2), value: engine.envelopeLevel)

            ScrollView {
                VStack(spacing: 18) {
                    headerView

                    if let error = engine.audioErrorMessage {
                        errorBanner(error)
                    }

                    if horizontalSizeClass == .regular {
                        HStack(alignment: .top, spacing: 20) {
                            VStack(spacing: 18) {
                                transportSection
                                pitchSection
                            }
                            .frame(maxWidth: .infinity)

                            VStack(spacing: 18) {
                                toneSection
                                effectsSection
                            }
                            .frame(maxWidth: .infinity)
                        }
                    } else {
                        VStack(spacing: 16) {
                            transportSection
                            pitchSection
                            toneSection
                            effectsSection
                        }
                    }
                }
                .padding(.horizontal, horizontalSizeClass == .regular ? 32 : 18)
                .padding(.vertical, 20)
                .frame(maxWidth: 980)
                .frame(maxWidth: .infinity)
            }
            .scrollIndicators(.hidden)
        }
    }

    // MARK: - Sections

    private var headerView: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 2) {
                Text("DRONER")
                    .font(.title2.weight(.bold))
                    .tracking(3.0)
                    .foregroundStyle(.white)
                Text("Ambient Cello Drone")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(DronerTheme.secondaryText)
            }

            Spacer()

            HStack(spacing: 6) {
                Image(systemName: "waveform")
                    .font(.callout)
                    .foregroundStyle(DronerTheme.accentGlow)
                    .symbolEffect(.variableColor.iterative, isActive: engine.envelopeLevel > 0.05)
                Text(engine.pitch.displayName)
                    .font(.headline.monospacedDigit().weight(.bold))
                    .foregroundStyle(.white)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(
                Capsule()
                    .fill(DronerTheme.surface)
                    .overlay(Capsule().stroke(DronerTheme.border, lineWidth: 1))
            )
        }
    }

    private var transportSection: some View {
        TransportControlsView(
            playbackState: engine.playbackState,
            isPlayingTarget: engine.isPlayingTarget,
            envelopeLevel: engine.envelopeLevel,
            onStart: { engine.start() },
            onStop: { engine.stop() }
        )
    }

    private var pitchSection: some View {
        PitchControlView(
            selectedNote: $engine.note,
            selectedOctave: $engine.octave
        )
    }

    private var toneSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("OUTPUT & TONE")
                .font(.caption.weight(.semibold))
                .tracking(1.4)
                .foregroundStyle(DronerTheme.secondaryText)

            ParameterSliderRow(
                title: "Volume",
                systemImage: "speaker.wave.2.fill",
                valueText: formatPercent(engine.volume),
                value: $engine.volume
            )

            Divider().overlay(DronerTheme.border)

            ParameterSliderRow(
                title: "Low-Pass Filter",
                systemImage: "slider.horizontal.below.rectangle",
                valueText: formatFrequency(engine.lowPassCutoffHz),
                value: $engine.lowPassNormalized
            )
        }
        .padding(16)
        .background(cardBackground)
    }

    private var effectsSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("SPACE & MODULATION")
                .font(.caption.weight(.semibold))
                .tracking(1.4)
                .foregroundStyle(DronerTheme.secondaryText)

            ParameterSliderRow(
                title: "Reverb Level",
                systemImage: "dot.radiowaves.left.and.right",
                valueText: formatPercent(engine.reverbLevel),
                value: $engine.reverbLevel
            )

            Divider().overlay(DronerTheme.border)

            ParameterSliderRow(
                title: "Chorus Level",
                systemImage: "water.waves",
                valueText: formatPercent(engine.chorusLevel),
                value: $engine.chorusLevel
            )

            Divider().overlay(DronerTheme.border)

            ParameterSliderRow(
                title: "Chorus Speed",
                systemImage: "metronome.fill",
                valueText: String(format: "%.2f Hz", engine.chorusSpeedHz),
                value: $engine.chorusSpeedNormalized
            )
        }
        .padding(16)
        .background(cardBackground)
    }

    private var cardBackground: some View {
        RoundedRectangle(cornerRadius: 18, style: .continuous)
            .fill(DronerTheme.surface)
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .stroke(DronerTheme.border, lineWidth: 1)
            )
    }

    private func errorBanner(_ message: String) -> some View {
        HStack(spacing: 10) {
            Image(systemName: "exclamationmark.triangle.fill")
                .foregroundStyle(.yellow)
            Text(message)
                .font(.caption)
                .foregroundStyle(.white.opacity(0.9))
            Spacer()
        }
        .padding(12)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(Color.yellow.opacity(0.14))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .stroke(Color.yellow.opacity(0.35), lineWidth: 1)
                )
        )
    }

    // MARK: - Formatting

    private func formatPercent(_ value: Double) -> String {
        "\(Int((value * 100.0).rounded()))%"
    }

    private func formatFrequency(_ hz: Double) -> String {
        if hz >= 1000.0 {
            return String(format: "%.2f kHz", hz / 1000.0)
        } else {
            return "\(Int(hz.rounded())) Hz"
        }
    }
}

#Preview {
    ContentView(engine: DroneAudioEngine())
        .preferredColorScheme(.dark)
}
