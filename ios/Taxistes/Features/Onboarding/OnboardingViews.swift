import SwiftUI

/// First launch: pick fr / en / ar-TN (mockup 01).
struct LanguageChoiceView: View {
    @Environment(Localizer.self) private var l
    let onDone: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            Spacer()
            VStack(alignment: .leading, spacing: 8) {
                Image(systemName: "car.side.fill")
                    .font(.system(size: 34))
                    .foregroundStyle(Theme.onPrimary)
                    .frame(width: 72, height: 72)
                    .background(Theme.primary, in: .rect(cornerRadius: 18))
                Text("Taxistes").font(.largeTitle.bold()).foregroundStyle(Theme.ink)
                Text(l.t("onboarding.tagline")).font(.title3).foregroundStyle(Theme.secondary)
            }
            Text(l.t("onboarding.chooseLanguage")).font(.headline).foregroundStyle(Theme.ink)
            VStack(spacing: 10) {
                ForEach(AppLanguage.allCases) { language in
                    Button {
                        l.language = language
                    } label: {
                        HStack {
                            Text(language.nativeName).font(.body.weight(.medium))
                            Spacer()
                            Image(systemName: l.language == language ? "checkmark.circle.fill" : "circle")
                                .foregroundStyle(l.language == language ? Theme.ink : Theme.border)
                        }
                        .foregroundStyle(Theme.ink)
                        .padding(.horizontal, 16)
                        .frame(minHeight: 56)
                        .background(Theme.surface, in: .rect(cornerRadius: Theme.cardRadius))
                        .overlay(RoundedRectangle(cornerRadius: Theme.cardRadius)
                            .stroke(l.language == language ? Theme.primary : Theme.border, lineWidth: l.language == language ? 2 : 1))
                        .environment(\.layoutDirection, language.layoutDirection)
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(l.language == language ? .isSelected : [])
                }
            }
            Text(l.t("onboarding.changeLater")).font(.footnote).foregroundStyle(Theme.secondary)
            Spacer()
            Button(l.t("common.continue")) {
                l.language = l.language // persists the (possibly default) choice
                onDone()
            }
            .buttonStyle(.primary)
            .accessibilityIdentifier("language.continue")
        }
        .padding(Theme.gutter)
        .background(Theme.background)
    }
}

/// Three intro pages (mockup 02).
struct OnboardingView: View {
    @Environment(Localizer.self) private var l
    let onDone: () -> Void
    @State private var page = 0

    private let pages: [(icon: String, key: String)] = [
        ("person.fill.questionmark", "onboarding.anonymous"),
        ("list.number", "onboarding.steps"),
        ("map.fill", "onboarding.map"),
    ]

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Spacer()
                Button(l.t("onboarding.skip"), action: onDone)
                    .foregroundStyle(Theme.secondary)
                    .accessibilityIdentifier("onboarding.skip")
            }
            .padding(Theme.gutter)
            TabView(selection: $page) {
                ForEach(pages.indices, id: \.self) { index in
                    VStack(spacing: 20) {
                        Image(systemName: pages[index].icon)
                            .font(.system(size: 56))
                            .foregroundStyle(Theme.onPrimary)
                            .frame(width: 140, height: 140)
                            .background(Theme.primary, in: .circle)
                        Text(l.t(pages[index].key + ".title")).font(.title2.bold()).foregroundStyle(Theme.ink)
                        Text(l.t(pages[index].key + ".body"))
                            .font(.body).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                    }
                    .padding(Theme.gutter)
                    .tag(index)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .always))
            .indexViewStyle(.page(backgroundDisplayMode: .always))
            Button(page == pages.count - 1 ? l.t("onboarding.start") : l.t("onboarding.next")) {
                if page == pages.count - 1 { onDone() } else { withAnimation { page += 1 } }
            }
            .buttonStyle(.primary)
            .padding(Theme.gutter)
        }
        .background(Theme.background)
    }
}
