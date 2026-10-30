import SwiftUI

/// Which reports of a taxi to list; the raw value is the `polarity` query parameter.
enum TaxiReportFilter: String, CaseIterable, Hashable {
    case negative = "NEGATIVE", positive = "POSITIVE", all = "ALL"
}

/// The published reports of one taxi, problems or praise, latest first, as public cards (type, date, coarse
/// place, reliability, the author's pseudonym). A tap opens the full card.
struct TaxiReportsView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    let taxi: TaxiSummary
    @State var filter: TaxiReportFilter

    @State private var items: [ReportCard] = []
    @State private var total = 0
    @State private var page = 0
    @State private var loading = false
    @State private var loaded = false
    @State private var error: Error?
    @State private var selected: MapScreen.SelectedReport?

    private static let pageSize = 20

    var body: some View {
        List {
            Section {
                Picker(l.t("taxiReports.filter"), selection: $filter) {
                    ForEach(TaxiReportFilter.allCases, id: \.self) { Text(l.t("taxiReports.\($0.rawValue)")).tag($0) }
                }
                .pickerStyle(.segmented)
                .accessibilityIdentifier("taxiReports.filter")
            }
            if let error {
                Section { ErrorBanner(message: l.message(for: error)) { Task { await load(0) } }.listRowInsets(EdgeInsets()) }
            }
            Section {
                ForEach(items, id: \.id) { card in
                    Button { selected = MapScreen.SelectedReport(id: card.id) } label: { row(card) }
                        .buttonStyle(.plain)
                }
                if loading {
                    ProgressView().frame(maxWidth: .infinity)
                } else if items.count < total {
                    Button(l.t("taxiReports.more")) { Task { await load(page + 1) } }
                }
            } header: {
                if loaded {
                    Text(items.isEmpty ? l.t("taxiReports.empty") : l.t("taxiReports.count", total))
                }
            } footer: {
                Text(l.t("taxi.disclaimer"))
            }
        }
        .navigationTitle(TaxiDetailView.title(taxi, l))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: "\(filter.rawValue)|\(l.language)") { await load(0) }
        .sheet(item: $selected) { selection in
            NavigationStack { ReportCardView(id: selection.id) }
                .presentationDetents([.medium, .large])
        }
    }

    private func row(_ card: ReportCard) -> some View {
        let type = reference.type(card.incidentType)
        return VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 8) {
                Circle().fill(type?.isPositive == true ? Theme.good : Theme.severity(type?.severity ?? 3)).frame(width: 10, height: 10)
                Text(type?.label ?? card.incidentType).font(.headline).foregroundStyle(Theme.ink)
                Spacer()
                ReliabilityBadge(level: card.reliabilityLevel)
            }
            Text([card.occurredAt.map(l.dateTime), card.area?.name,
                  l.t("card.author") + " " + (card.author ?? l.t("card.anonymous"))]
                    .compactMap { $0 }.joined(separator: " · "))
                .font(.caption).foregroundStyle(Theme.secondary)
        }
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    private func load(_ next: Int) async {
        loading = true
        error = nil
        defer { loading = false }
        do {
            let result = try await app.api.taxiReports(taxiId: taxi.id, polarity: filter.rawValue, page: next, size: Self.pageSize)
            items = next == 0 ? result.items : items + result.items
            total = result.totalItems
            page = next
            loaded = true
        } catch {
            if !(error is CancellationError) { self.error = error }
        }
    }
}
