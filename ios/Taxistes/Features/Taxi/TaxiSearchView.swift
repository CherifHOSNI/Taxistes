import SwiftUI

/// Look up a taxi by plate, or by number and governorate (mockup 08, plan §9.12).
/// Results are kept on the phone so recent lookups stay viewable offline.
struct TaxiSearchView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(GazetteerStore.self) private var gazetteer
    @Environment(TaxiHistory.self) private var history

    @State private var identifier: TaxiIdentifier = .plate
    @State private var series = ""
    @State private var number = ""
    @State private var taxiNumber = ""
    @State private var governorate: String?
    @State private var searching = false
    @State private var shown: TaxiHistory.Entry?
    @State private var shownIsCached = false
    @State private var error: Error?
    @FocusState private var focused: Bool

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text(l.t("taxi.lead")).font(.subheadline).foregroundStyle(Theme.secondary)
                ChoiceBar(options: [(TaxiIdentifier.plate, l.t("taxi.byPlate")), (.number, l.t("taxi.byNumber"))], selection: $identifier)
                form
                Button {
                    Task { await search() }
                } label: {
                    if searching { ProgressView().tint(Theme.onPrimary) } else { Text(l.t("taxi.search")) }
                }
                .buttonStyle(.primary)
                .disabled(query == nil || searching)
                .accessibilityIdentifier("taxi.search")

                if let error, shown == nil {
                    ErrorBanner(message: l.message(for: error)) { Task { await search() } }
                }
                if let shown {
                    results(shown)
                } else if !history.entries.isEmpty {
                    recent
                }
            }
            .padding(Theme.gutter)
        }
        .background(Theme.background)
        .navigationTitle(l.t("taxi.title"))
        .navigationDestination(for: TaxiSummary.self) { TaxiDetailView(taxi: $0) }
        .onChange(of: app.searchFocusRequest, initial: true) { _, request in
            if request > 0 { focused = true }
        }
    }

    @ViewBuilder
    private var form: some View {
        switch identifier {
        case .plate:
            FieldLabel(text: l.t("taxi.plate"))
            PlateField(series: $series, number: $number).focused($focused)
        case .number:
            FieldLabel(text: l.t("taxi.number"))
            TextField(l.t("taxi.numberPlaceholder"), text: $taxiNumber)
                .keyboardType(.numberPad)
                .focused($focused)
                .fieldStyle()
                .accessibilityIdentifier("taxi.number")
            FieldLabel(text: l.t("taxi.governorate"), optional: l.t("common.optional"))
            Menu {
                Button(l.t("taxi.anyGovernorate")) { governorate = nil }
                ForEach(governorates) { entry in
                    Button(entry.name(l.language)) { governorate = entry.code }
                }
            } label: {
                HStack {
                    Text(gazetteer.gazetteer?[governorate]?.name(l.language) ?? l.t("taxi.anyGovernorate"))
                    Spacer()
                    Image(systemName: "chevron.up.chevron.down").font(.caption)
                }
                .foregroundStyle(Theme.ink)
                .fieldStyle()
            }
        }
    }

    private var governorates: [Gazetteer.Entry] {
        (gazetteer.gazetteer?.governorates ?? [])
            .sorted { $0.name(l.language).localizedCompare($1.name(l.language)) == .orderedAscending }
    }

    private var query: TaxiQuery? {
        switch identifier {
        case .plate:
            Plate.compose(series: series, number: number).flatMap(Plate.normalize).map { TaxiQuery(plate: $0) }
        case .number:
            Plate.normalizeNumber(taxiNumber).map { TaxiQuery(number: $0, governorate: governorate) }
        }
    }

    private func search() async {
        guard let query else { return }
        focused = false
        searching = true
        defer { searching = false }
        do {
            let lookup = try await app.api.lookupTaxi(plate: query.plate, number: query.number, governorate: query.governorate)
            history.record(query, lookup.matches)
            shown = history.entry(for: query)
            shownIsCached = false
            error = nil
        } catch APIError.offline where history.entry(for: query) != nil {
            shown = history.entry(for: query)
            shownIsCached = true
        } catch {
            self.error = error
            shown = nil
        }
    }

    @ViewBuilder
    private func results(_ entry: TaxiHistory.Entry) -> some View {
        if shownIsCached {
            Label(l.t("taxi.cached", l.dateTime(entry.fetchedAt)), systemImage: "wifi.slash")
                .font(.footnote).foregroundStyle(Theme.warning)
        }
        let visible = entry.matches.filter { $0.totalReports > 0 }
        if visible.isEmpty {
            Card {
                Text(l.t("taxi.noReports.title")).font(.headline).foregroundStyle(Theme.ink)
                Text(l.t("taxi.noReports.body")).font(.subheadline).foregroundStyle(Theme.secondary)
                Button(l.t("taxi.reportFirst")) { app.startReport(prefill(entry.query)) }
                    .font(.subheadline.weight(.semibold))
                    .padding(.top, 4)
            }
            .accessibilityIdentifier("taxi.noReports")
        } else {
            Text(l.t("taxi.results").uppercased(with: l.locale)).font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
            VStack(spacing: 0) {
                ForEach(visible) { taxi in
                    NavigationLink(value: taxi) { TaxiRow(taxi: taxi) }
                        .buttonStyle(.plain)
                    if taxi.id != visible.last?.id { Divider().padding(.leading, 16) }
                }
            }
            .background(Theme.surface, in: .rect(cornerRadius: Theme.cardRadius))
        }
    }

    private var recent: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(l.t("taxi.recent").uppercased(with: l.locale)).font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
                Spacer()
                Button(l.t("taxi.clearRecent")) { history.clear() }.font(.caption)
            }
            VStack(spacing: 0) {
                ForEach(history.entries) { entry in
                    Button {
                        shown = entry
                        shownIsCached = true
                    } label: {
                        HStack {
                            Image(systemName: "clock.arrow.circlepath").foregroundStyle(Theme.secondary)
                            Text(label(entry.query)).foregroundStyle(Theme.ink)
                            Spacer()
                            Text(l.relative(entry.fetchedAt)).font(.caption).foregroundStyle(Theme.secondary)
                        }
                        .padding(14)
                        .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    Divider().padding(.leading, 14)
                }
            }
            .background(Theme.surface, in: .rect(cornerRadius: Theme.cardRadius))
        }
    }

    private func label(_ query: TaxiQuery) -> String {
        if let plate = query.plate { return Plate.display(plate) }
        let number = l.t("taxi.numberShort", query.number ?? "")
        guard let code = query.governorate else { return number }
        return "\(number) · \(gazetteer.gazetteer?[code]?.name(l.language) ?? code)"
    }

    private func prefill(_ query: TaxiQuery) -> ReportPrefill {
        ReportPrefill(plate: query.plate, taxiNumber: query.number, governorate: query.governorate)
    }
}

private struct TaxiRow: View {
    @Environment(Localizer.self) private var l
    let taxi: TaxiSummary

    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                Text(TaxiDetailView.title(taxi, l)).font(.system(.headline, design: .monospaced)).foregroundStyle(Theme.ink)
                    .environment(\.layoutDirection, .leftToRight)
                Text([taxi.governorate?.name, l.t("taxi.reportCount", taxi.totalReports)].compactMap { $0 }.joined(separator: " · "))
                    .font(.caption).foregroundStyle(Theme.secondary)
            }
            Spacer()
            Image(systemName: "chevron.forward").font(.caption).foregroundStyle(Theme.secondary)
        }
        .padding(16)
        .contentShape(.rect)
    }
}
