import SwiftUI

/// General information served by the backend (fixable without a release); the last copy is shown while offline.
struct RightsView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @State private var rights: Rights?
    @State private var error: Error?
    @State private var unavailable = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if let rights {
                    content(rights)
                } else if unavailable {
                    Card { Text(l.t("rights.unavailable")).foregroundStyle(Theme.ink) }
                } else if let error {
                    ErrorBanner(message: l.message(for: error)) { Task { await load() } }
                } else {
                    ProgressView().frame(maxWidth: .infinity)
                }
                NavigationLink { EmergencyView() } label: {
                    Label(l.t("rights.toEmergency"), systemImage: "phone.fill")
                }
                .buttonStyle(.secondary)
            }
            .padding(Theme.gutter)
        }
        .background(Theme.background)
        .navigationTitle(rights?.title ?? l.t("help.rights"))
        .task(id: l.language) {
            rights = app.rights.cached(l.language)
            await load()
        }
    }

    private func load() async {
        do {
            rights = try await app.rights.refresh(l.language)
            error = nil
            unavailable = false
        } catch let failure as APIError where failure.status == 404 {
            rights = nil
            unavailable = true
        } catch {
            // offline with a saved copy: the copy is enough
            if rights == nil { self.error = error }
        }
    }

    @ViewBuilder
    private func content(_ rights: Rights) -> some View {
        if rights.provisional == true {
            Label { Text(l.t("rights.provisional")).foregroundStyle(Theme.ink) } icon: {
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(Theme.warning)
            }
            .font(.subheadline)
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Theme.warning.opacity(0.12), in: .rect(cornerRadius: Theme.cardRadius))
            .accessibilityIdentifier("rights.provisional")
        }
        if let intro = rights.intro {
            Text(intro).font(.subheadline).foregroundStyle(Theme.secondary)
        }
        ForEach(rights.sections) { section in
            Card {
                Text(section.title).font(.headline).foregroundStyle(Theme.ink).accessibilityAddTraits(.isHeader)
                ForEach(Array(section.paragraphs.enumerated()), id: \.offset) { _, paragraph in
                    Text(paragraph).foregroundStyle(Theme.ink).fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        if let updated = rights.updatedOn.flatMap(Self.day) {
            Text(l.t("rights.updated", updated.formatted(Date.FormatStyle(date: .long, time: .omitted, locale: l.locale))))
                .font(.footnote).foregroundStyle(Theme.secondary)
        }
    }

    private static func day(_ text: String) -> Date? {
        try? Date(text, strategy: Date.ISO8601FormatStyle().year().month().day())
    }
}
