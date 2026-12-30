import SwiftUI

enum DronerTheme {
    static let background = Color(red: 0.055, green: 0.055, blue: 0.075)
    static let surface = Color(red: 0.105, green: 0.105, blue: 0.135)
    static let surfaceElevated = Color(red: 0.145, green: 0.145, blue: 0.185)
    static let accidentalKey = Color(red: 0.075, green: 0.075, blue: 0.10)
    static let accent = Color(red: 0.88, green: 0.60, blue: 0.30)
    static let accentGlow = Color(red: 0.95, green: 0.68, blue: 0.36)
    static let stopRed = Color(red: 0.82, green: 0.34, blue: 0.32)
    static let border = Color.white.opacity(0.08)
    static let secondaryText = Color.white.opacity(0.62)
}

struct ParameterSliderRow: View {
    let title: String
    let systemImage: String
    let valueText: String
    @Binding var value: Double
    var range: ClosedRange<Double> = 0.0...1.0

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Image(systemName: systemImage)
                    .font(.subheadline)
                    .foregroundStyle(DronerTheme.accent)
                    .frame(width: 20)

                Text(title)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.white.opacity(0.92))

                Spacer()

                Text(valueText)
                    .font(.subheadline.monospacedDigit().weight(.semibold))
                    .foregroundStyle(DronerTheme.accentGlow)
            }

            Slider(value: $value, in: range)
                .tint(DronerTheme.accent)
                .accessibilityLabel(title)
                .accessibilityValue(valueText)
        }
        .padding(.vertical, 2)
    }
}
