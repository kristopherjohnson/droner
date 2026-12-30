import SwiftUI

struct TransportControlsView: View {
    let playbackState: DronePlaybackState
    let isPlayingTarget: Bool
    let envelopeLevel: Double
    let onStart: () -> Void
    let onStop: () -> Void

    var body: some View {
        VStack(spacing: 14) {
            HStack(spacing: 12) {
                Button(action: onStart) {
                    HStack(spacing: 8) {
                        Image(systemName: "play.fill")
                            .font(.headline)
                        Text("Start")
                            .font(.headline.weight(.semibold))
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 54)
                    .background(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(isPlayingTarget ? DronerTheme.accent : DronerTheme.accent.opacity(0.22))
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(DronerTheme.accent.opacity(isPlayingTarget ? 0.9 : 0.45), lineWidth: 1.5)
                    )
                    .foregroundStyle(isPlayingTarget ? Color.black : DronerTheme.accentGlow)
                }
                .buttonStyle(.plain)
                .disabled(isPlayingTarget)
                .sensoryFeedback(.impact(weight: .medium), trigger: isPlayingTarget)

                Button(action: onStop) {
                    HStack(spacing: 8) {
                        Image(systemName: "stop.fill")
                            .font(.headline)
                        Text("Stop")
                            .font(.headline.weight(.semibold))
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 54)
                    .background(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(
                                !isPlayingTarget && playbackState == .stopped
                                    ? DronerTheme.surfaceElevated.opacity(0.6)
                                    : DronerTheme.stopRed.opacity(isPlayingTarget ? 0.28 : 0.16)
                            )
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(
                                !isPlayingTarget && playbackState == .stopped
                                    ? DronerTheme.border
                                    : DronerTheme.stopRed.opacity(0.6),
                                lineWidth: 1.5
                            )
                    )
                    .foregroundStyle(
                        !isPlayingTarget && playbackState == .stopped
                            ? Color.white.opacity(0.35)
                            : Color.white.opacity(0.92)
                    )
                }
                .buttonStyle(.plain)
                .disabled(!isPlayingTarget && playbackState == .stopped)
                .sensoryFeedback(.impact(weight: .light), trigger: !isPlayingTarget)
            }

            // Smooth fade envelope indicator bar
            VStack(spacing: 6) {
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule()
                            .fill(Color.white.opacity(0.08))
                        Capsule()
                            .fill(
                                LinearGradient(
                                    colors: [DronerTheme.accent.opacity(0.75), DronerTheme.accentGlow],
                                    startPoint: .leading,
                                    endPoint: .trailing
                                )
                            )
                            .frame(width: max(0, geo.size.width * envelopeLevel))
                            .animation(.linear(duration: 0.06), value: envelopeLevel)
                    }
                }
                .frame(height: 6)

                HStack {
                    HStack(spacing: 6) {
                        Circle()
                            .fill(envelopeLevel > 0.01 ? DronerTheme.accentGlow : Color.white.opacity(0.25))
                            .frame(width: 7, height: 7)
                            .shadow(color: DronerTheme.accentGlow.opacity(envelopeLevel * 0.9), radius: 5)
                        Text(playbackState.statusLabel)
                            .font(.caption.weight(.medium))
                            .foregroundStyle(DronerTheme.secondaryText)
                    }
                    Spacer()
                    Text("\(Int((envelopeLevel * 100).rounded()))%")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(DronerTheme.secondaryText)
                }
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
