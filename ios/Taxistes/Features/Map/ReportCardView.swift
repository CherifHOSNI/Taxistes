import SwiftUI

/// Anonymised public view of one report (mockup 10, without free text until moderation exists).
struct ReportCardView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    @Environment(\.dismiss) private var dismiss
    let id: UUID

    @State private var card: ReportCard?
    @State private var error: Error?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if let card {
                    content(card)
                } else if let error {
                    ErrorBanner(message: l.message(for: error)) { Task { await load() } }
                } else {
                    ProgressView().frame(maxWidth: .infinity).padding(40)
                }
            }
            .padding(Theme.gutter)
        }
        .background(Theme.background)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button(l.t("common.close")) { dismiss() } }
        }
        .task(id: l.language) { await load() }
    }

    @ViewBuilder
    private func content(_ card: ReportCard) -> some View {
        let type = reference.type(card.incidentType)
        HStack(spacing: 10) {
            if type?.isPositive == true {
                Image(systemName: "hand.thumbsup.fill").foregroundStyle(Theme.good)
                Text(l.t("card.positive")).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.good)
            } else {
                SeverityBadge(level: type?.severity ?? 3)
                Text(l.t("card.severity", type?.severity ?? 3)).font(.subheadline.weight(.semibold))
                    .foregroundStyle(Theme.severity(type?.severity ?? 3))
            }
            Spacer()
            ReliabilityBadge(level: card.reliabilityLevel)
        }
        Text(type?.label ?? card.incidentType).font(.title2.bold()).foregroundStyle(Theme.ink)
        if let description = type?.description {
            Text(description).font(.subheadline).foregroundStyle(Theme.secondary)
        }
        Text(l.t("reliability.hint")).font(.footnote).foregroundStyle(Theme.secondary)
        Card {
            row(l.t("card.when"), card.occurredAt.map(l.dateTime) ?? "—")
            Divider()
            row(l.t("card.where"), place(card))
            Divider()
            row(l.t("card.author"), card.author ?? l.t("card.anonymous"))
            Divider()
            row(l.t("card.precision"), l.t("precision.\(card.locationMode?.rawValue ?? "NONE")"))
        }
        Label(l.t("card.privacy"), systemImage: "lock.shield")
            .font(.footnote).foregroundStyle(Theme.secondary)
        // the statistics stop at the municipality: a quartier's card points to its governorate
        let statsArea = card.area?.level == .neighbourhood || card.area?.level == .sector ? card.governorate : card.area ?? card.governorate
        if let statsArea {
            NavigationLink { StatsView(areaCode: statsArea.code) } label: {
                Label(l.t("stats.forArea", statsArea.name), systemImage: "clock")
            }
            .buttonStyle(.secondary)
            .accessibilityIdentifier("card.stats")
        }
    }

    private func place(_ card: ReportCard) -> String {
        let names = [card.area?.name, card.governorate?.name].compactMap { $0 }
        return names.isEmpty ? l.t("card.unknownPlace") : Array(NSOrderedSet(array: names)).compactMap { $0 as? String }.joined(separator: ", ")
    }

    private func row(_ label: String, _ value: String) -> some View {
        HStack(alignment: .firstTextBaseline) {
            Text(label).font(.subheadline).foregroundStyle(Theme.secondary)
            Spacer()
            Text(value).font(.subheadline.weight(.medium)).foregroundStyle(Theme.ink).multilineTextAlignment(.trailing)
        }
    }

    private func load() async {
        do {
            card = try await app.api.report(id: id)
            error = nil
        } catch {
            self.error = error
        }
    }
}
