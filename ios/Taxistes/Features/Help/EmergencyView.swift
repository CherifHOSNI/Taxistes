import SwiftUI

/// Tunisian emergency services, built into the app so the screen works offline.
nonisolated enum EmergencyNumber: String, CaseIterable, Identifiable {
    case police = "197"
    case nationalGuard = "193"
    case samu = "190"
    case civilProtection = "198"

    var id: String { rawValue }
    var key: String {
        switch self {
        case .police: "police"
        case .nationalGuard: "nationalGuard"
        case .samu: "samu"
        case .civilProtection: "civilProtection"
        }
    }
}

/// A tap hands the number to the Phone app, which asks before calling: the call stays the user's choice.
struct EmergencyView: View {
    @Environment(Localizer.self) private var l
    @Environment(\.openURL) private var openURL
    var onReport: (() -> Void)?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text(l.t("emergency.lead")).font(.subheadline).foregroundStyle(Theme.secondary)
                ForEach(EmergencyNumber.allCases) { service in
                    Button {
                        if let url = URL(string: "tel:\(service.rawValue)") { openURL(url) }
                    } label: {
                        row(service)
                    }
                    .buttonStyle(.plain)
                    .accessibilityElement(children: .combine)
                    .accessibilityLabel("\(service.rawValue), \(l.t("emergency.\(service.key).name"))")
                    .accessibilityHint(l.t("emergency.\(service.key).when"))
                    .accessibilityIdentifier("emergency.\(service.rawValue)")
                }
                Text(l.t("emergency.offline")).font(.footnote).foregroundStyle(Theme.secondary)

                Card {
                    Text(l.t("emergency.safety.title")).font(.headline).foregroundStyle(Theme.ink)
                        .accessibilityAddTraits(.isHeader)
                    ForEach(["getOut", "note", "share"], id: \.self) { tip in
                        Label(l.t("emergency.safety.\(tip)"), systemImage: "circle.fill")
                            .labelStyle(BulletLabelStyle())
                            .foregroundStyle(Theme.ink)
                    }
                }
                NavigationLink { RightsView() } label: {
                    Label(l.t("help.rights"), systemImage: "book.closed")
                }
                .buttonStyle(.secondary)
                .accessibilityIdentifier("emergency.rights")
                if let onReport {
                    Button(l.t("emergency.toReport"), action: onReport).buttonStyle(.secondary)
                }
            }
            .padding(Theme.gutter)
        }
        .background(Theme.background)
        .navigationTitle(l.t("emergency.title"))
    }

    private func row(_ service: EmergencyNumber) -> some View {
        // the hint gets the card's full width: beside the large digits it was cut at large text sizes
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 16) {
                Text(service.rawValue)
                    .font(.largeTitle.weight(.heavy).monospacedDigit())
                    .foregroundStyle(Theme.error)
                    .environment(\.layoutDirection, .leftToRight)
                Text(l.t("emergency.\(service.key).name")).font(.headline).foregroundStyle(Theme.ink)
                Spacer(minLength: 0)
                Image(systemName: "phone.fill").foregroundStyle(Theme.error)
            }
            Text(l.t("emergency.\(service.key).when")).font(.footnote).foregroundStyle(Theme.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.surface, in: .rect(cornerRadius: Theme.cardRadius))
        .overlay(RoundedRectangle(cornerRadius: Theme.cardRadius).stroke(Theme.error, lineWidth: 2))
        .contentShape(.rect)
    }
}

/// A small dot before each tip, aligned on the first line.
private struct BulletLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 10) {
            configuration.icon.font(.system(size: 6)).accessibilityHidden(true)
            configuration.title
        }
    }
}
