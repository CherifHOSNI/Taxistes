import SwiftUI

/// Yellow call to action (`Signaler`, `Continuer`…).
struct PrimaryButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline)
            .frame(maxWidth: .infinity, minHeight: 50)
            .foregroundStyle(Theme.onPrimary)
            .background(Theme.primary.opacity(isEnabled ? 1 : 0.4), in: .rect(cornerRadius: Theme.controlRadius))
            .opacity(configuration.isPressed ? 0.8 : 1)
    }
}

struct SecondaryButtonStyle: ButtonStyle {
    var role: ButtonRole?

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline)
            .frame(maxWidth: .infinity, minHeight: 48)
            .foregroundStyle(role == .destructive ? Theme.error : Theme.ink)
            .background(Theme.surface, in: .rect(cornerRadius: Theme.controlRadius))
            .overlay(RoundedRectangle(cornerRadius: Theme.controlRadius).stroke(Theme.border))
            .opacity(configuration.isPressed ? 0.7 : 1)
    }
}

extension ButtonStyle where Self == PrimaryButtonStyle {
    static var primary: PrimaryButtonStyle { PrimaryButtonStyle() }
}

extension ButtonStyle where Self == SecondaryButtonStyle {
    static var secondary: SecondaryButtonStyle { SecondaryButtonStyle() }
    static var destructive: SecondaryButtonStyle { SecondaryButtonStyle(role: .destructive) }
}

/// White rounded surface.
struct Card<Content: View>: View {
    var padding: CGFloat = 16
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) { content }
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Theme.surface, in: .rect(cornerRadius: Theme.cardRadius))
    }
}

/// Small coloured disc with the severity digit (mockup 05).
/// "Low / Medium / High reliability" chip of a report.
struct ReliabilityBadge: View {
    @Environment(Localizer.self) private var l
    let level: Reliability?

    var body: some View {
        if let level {
            let color = switch level {
            case .low: Theme.secondary
            case .medium: Theme.warning
            case .high: Theme.success
            }
            Text(l.t("reliability.\(level.rawValue)"))
                .font(.caption.weight(.semibold))
                .foregroundStyle(color)
                .padding(.horizontal, 10).padding(.vertical, 4)
                .background(color.opacity(0.12), in: .capsule)
                .accessibilityIdentifier("reliability")
        }
    }
}

struct SeverityBadge: View {
    let level: Int

    var body: some View {
        Text("\(level)")
            .font(.caption.bold())
            // white is readable only on the red of level 5; ink on the green, lime, amber and orange
            .foregroundStyle(level >= 5 ? .white : Theme.ink)
            .frame(width: 24, height: 24)
            .background(Theme.severity(level), in: .circle)
            .accessibilityHidden(true)
    }
}

struct StatusPill: View {
    @Environment(Localizer.self) private var l
    let status: ReportStatus

    var body: some View {
        Text(l.t("status.\(status.rawValue)"))
            .font(.caption.weight(.semibold))
            .padding(.horizontal, 10)
            .padding(.vertical, 4)
            .foregroundStyle(Theme.status(status))
            .background(Theme.status(status).opacity(0.12), in: .capsule)
    }
}

/// Bold field caption above an input.
struct FieldLabel: View {
    let text: String
    var optional: String?

    var body: some View {
        HStack(spacing: 6) {
            Text(text).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.ink)
            if let optional {
                Text(optional).font(.footnote).foregroundStyle(Theme.secondary)
            }
        }
    }
}

/// Bordered text-field look used across forms.
struct FieldBackground: ViewModifier {
    var invalid = false

    func body(content: Content) -> some View {
        content
            .padding(.horizontal, 14)
            .frame(minHeight: 50)
            .background(Theme.surface, in: .rect(cornerRadius: Theme.controlRadius))
            .overlay(RoundedRectangle(cornerRadius: Theme.controlRadius).stroke(invalid ? Theme.error : Theme.border))
    }
}

extension View {
    func fieldStyle(invalid: Bool = false) -> some View {
        modifier(FieldBackground(invalid: invalid))
    }
}

/// Segmented choice with the app's look (fixed width options, yellow selection). At the accessibility text
/// sizes the options stack, so a long label wraps instead of spilling out of the bar.
struct ChoiceBar<Value: Hashable>: View {
    let options: [(Value, String)]
    @Binding var selection: Value
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(spacing: 4)) : AnyLayout(HStackLayout(spacing: 4))
        layout {
            ForEach(options, id: \.0) { value, label in
                Button {
                    selection = value
                } label: {
                    Text(label)
                        .font(.subheadline.weight(.semibold))
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.vertical, 6)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .foregroundStyle(selection == value ? Theme.onPrimary : Theme.ink)
                        .background(selection == value ? Theme.primary : .clear, in: .rect(cornerRadius: 8))
                        .contentShape(.rect) // the whole option is the target, not only its text
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selection == value ? .isSelected : [])
            }
        }
        .padding(4)
        .background(Theme.surface, in: .rect(cornerRadius: Theme.controlRadius))
        .overlay(RoundedRectangle(cornerRadius: Theme.controlRadius).stroke(Theme.border))
    }
}

/// Inline error with an optional retry.
struct ErrorBanner: View {
    @Environment(Localizer.self) private var l
    let message: String
    var retry: (() -> Void)?

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(Theme.error)
            Text(message).font(.subheadline).foregroundStyle(Theme.ink).frame(maxWidth: .infinity, alignment: .leading)
            if let retry {
                Button(l.t("common.retry"), action: retry).font(.subheadline.weight(.semibold))
            }
        }
        .padding(12)
        .background(Theme.error.opacity(0.08), in: .rect(cornerRadius: Theme.controlRadius))
    }
}

/// Centered empty / error state (mockup 13).
struct StateView: View {
    let systemImage: String
    let title: String
    let message: String
    var action: (label: String, run: () -> Void)?

    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: systemImage)
                .font(.system(size: 40))
                .foregroundStyle(Theme.secondary)
            Text(title).font(.title3.weight(.semibold)).foregroundStyle(Theme.ink)
            Text(message).font(.subheadline).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
            if let action {
                Button(action.label, action: action.run).buttonStyle(.primary).padding(.top, 8)
            }
        }
        .padding(Theme.gutter)
        .frame(maxWidth: .infinity)
    }
}

/// `Étape 2 sur 4` progress bars (mockups 04–07).
struct StepProgress: View {
    @Environment(Localizer.self) private var l
    let step: Int
    let count: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                ForEach(1...count, id: \.self) { index in
                    Capsule().fill(index <= step ? Theme.ink : Theme.border).frame(height: 4)
                }
            }
            Text(l.t("report.step", step, count)).font(.footnote).foregroundStyle(Theme.secondary)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(l.t("report.step", step, count))
    }
}
