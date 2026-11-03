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
            row(l.t("vehicle.label"), l.t("vehicle.\(card.vehicleKind ?? VehicleKind.taxi.rawValue)"))
            Divider()
            if let plate = card.taxi?.plate {
                row(l.t("taxi.plate"), Plate.display(plate), leftToRight: true)
                Divider()
            }
            if let number = card.taxi?.taxiNumber {
                row(l.t("taxi.number"), number, leftToRight: true)
                Divider()
            }
            row(l.t("card.when"), card.occurredAt.map(l.dateTime) ?? "—")
            Divider()
            row(l.t("card.where"), place(card))
            Divider()
            row(l.t("card.author"), card.author ?? l.t("card.anonymous"))
            Divider()
            row(l.t("card.precision"), l.t("precision.\(card.locationMode?.rawValue ?? "NONE")"))
        }
        if let taxi = card.taxi {
            NavigationLink { TaxiRefView(ref: taxi) } label: {
                Label(l.t("card.openTaxi"), systemImage: "car")
            }
            .buttonStyle(.secondary)
            .accessibilityIdentifier("card.openTaxi")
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
        Divider()
        FlagSection(reportId: id) { dismiss() }
    }

    private func place(_ card: ReportCard) -> String {
        let names = [card.area?.name, card.governorate?.name].compactMap { $0 }
        return names.isEmpty ? l.t("card.unknownPlace") : Array(NSOrderedSet(array: names)).compactMap { $0 as? String }.joined(separator: ", ")
    }

    /// `leftToRight` for plates and numbers, which read the same way in Arabic.
    private func row(_ label: String, _ value: String, leftToRight: Bool = false) -> some View {
        HStack(alignment: .firstTextBaseline) {
            Text(label).font(.subheadline).foregroundStyle(Theme.secondary)
            Spacer()
            Text(value).font(.subheadline.weight(.medium)).foregroundStyle(Theme.ink).multilineTextAlignment(.trailing)
                .environment(\.layoutDirection, leftToRight ? .leftToRight : l.language.layoutDirection)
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

/// Flagging for moderators (§9.12): signed-in accounts only, attested like a report.
private struct FlagSection: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    let reportId: UUID
    /// Closes the card, so the profile tab can be shown.
    let close: () -> Void

    @State private var open = false
    @State private var reason: FlagRequest.Reason?
    @State private var comment = ""
    @State private var tried = false
    @State private var sending = false
    @State private var done = false
    @State private var error: Error?

    private static let commentMax = 500

    var body: some View {
        if done {
            Label(l.t("flag.done"), systemImage: "checkmark.circle")
                .font(.subheadline).foregroundStyle(Theme.good)
                .accessibilityIdentifier("flag.done")
        } else if !app.session.isSignedIn {
            VStack(alignment: .leading, spacing: 6) {
                Text(l.t("flag.needAccount")).font(.subheadline).foregroundStyle(Theme.secondary)
                Button(l.t("flag.toAccount")) { app.tab = .profile; close() }
            }
        } else if !open {
            Button { open = true } label: { Label(l.t("flag.open"), systemImage: "flag") }
                .accessibilityIdentifier("flag.open")
        } else {
            form
        }
    }

    private var form: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(l.t("flag.title")).font(.headline).foregroundStyle(Theme.ink)
            VStack(alignment: .leading, spacing: 0) {
                ForEach(FlagRequest.Reason.allCases, id: \.self) { r in
                    Button { reason = r } label: {
                        HStack {
                            Image(systemName: reason == r ? "largecircle.fill.circle" : "circle")
                                .foregroundStyle(reason == r ? Theme.ink : Theme.secondary)
                            Text(l.t("flag.reason.\(r.rawValue)")).foregroundStyle(Theme.ink)
                            Spacer()
                        }
                        .padding(.vertical, 8)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(reason == r ? [.isSelected] : [])
                    .accessibilityIdentifier("flag.reason.\(r.rawValue)")
                }
            }
            Text("\(l.t("flag.comment")) (\(l.t("common.optional")))").font(.subheadline).foregroundStyle(Theme.secondary)
            TextField("", text: $comment, axis: .vertical)
                .lineLimit(2...5)
                .textFieldStyle(.roundedBorder)
                .accessibilityLabel(l.t("flag.comment"))
                .onChange(of: comment) { _, new in if new.count > Self.commentMax { comment = String(new.prefix(Self.commentMax)) } }
            Text(l.t("flag.hint")).font(.footnote).foregroundStyle(Theme.secondary)
            if tried && reason == nil {
                Text(l.t("flag.pickReason")).font(.footnote).foregroundStyle(Theme.errorText)
            }
            if let error { ErrorBanner(message: l.message(for: error)) }
            HStack {
                Button(l.t("flag.send")) { Task { await send() } }
                    .buttonStyle(.primary).disabled(sending)
                    .accessibilityIdentifier("flag.send")
                Button(l.t("common.cancel")) { open = false }.buttonStyle(.secondary)
            }
        }
    }

    private func send() async {
        tried = true
        guard let reason, !sending else { return }
        sending = true
        defer { sending = false }
        let text = comment.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            try await app.api.flagReport(id: reportId, FlagRequest(reason: reason, comment: text.isEmpty ? nil : text))
            error = nil
            done = true
        } catch {
            self.error = error
        }
    }
}
