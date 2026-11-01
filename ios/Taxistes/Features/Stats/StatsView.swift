import SwiftUI

/// `GET /stats/times`: problems of the last 12 months by weekday and 3-hour slot, Tunis time. Counts under
/// `minCount` are null.
nonisolated struct TimeStats: Codable, Sendable {
    nonisolated struct Cell: Codable, Sendable {
        var weekday: Int
        var slot: Int
        var count: Int?
    }

    nonisolated struct WeekdayCount: Codable, Sendable {
        var weekday: Int
        var count: Int?
    }

    nonisolated struct SlotCount: Codable, Sendable {
        var slot: Int
        var count: Int?
    }

    nonisolated struct TypeCount: Codable, Sendable {
        var code: String
        var count: Int
    }

    var area: Area?
    /// `yyyy-MM-dd`, kept as text: the shared decoder reads instants only.
    var from: String
    var to: String
    var total: Int
    var minCount: Int
    var slotStarts: [Int]
    var cells: [Cell]
    var byWeekday: [WeekdayCount]
    var bySlot: [SlotCount]
    var topTypes: [TypeCount]

    func count(weekday: Int, slot: Int) -> Int? {
        cells.first { $0.weekday == weekday && $0.slot == slot }?.count
    }
}

extension APIClient {
    /// No area: the whole of Tunisia. Governorate, delegation or municipality codes only.
    func timeStats(area: String?) async throws -> TimeStats {
        try await send(APIRequest(path: "api/v1/stats/times", query: area.map { [URLQueryItem(name: "area", value: $0)] } ?? []))
    }
}

/// When problems happen in a zone (Phase 10). Zones go down to the municipality, never to a taxi.
struct StatsView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    @Environment(GazetteerStore.self) private var gazetteerStore
    @State var areaCode: String?
    @State private var stats: TimeStats?
    @State private var error: Error?
    @State private var picking = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text(l.t("stats.lead")).font(.subheadline).foregroundStyle(Theme.secondary)
                Card {
                    Text(l.t("stats.zone")).font(.headline).foregroundStyle(Theme.ink)
                    if let areaCode {
                        Text(stats?.area?.name ?? areaCode).foregroundStyle(Theme.ink)
                        Button(l.t("stats.allTunisia")) { self.areaCode = nil }.buttonStyle(.secondary)
                    } else {
                        Text(l.t("stats.allTunisiaShown")).foregroundStyle(Theme.ink)
                        if gazetteerStore.gazetteer != nil {
                            Button(l.t("stats.pickZone")) { picking = true }.buttonStyle(.secondary)
                                .accessibilityIdentifier("stats.pick")
                        }
                    }
                }
                if let stats {
                    content(stats)
                } else if let error {
                    ErrorBanner(message: l.message(for: error)) { Task { await load() } }
                } else {
                    ProgressView().frame(maxWidth: .infinity).padding(40)
                }
            }
            .padding(Theme.gutter)
        }
        .background(Theme.background)
        .navigationTitle(l.t("stats.title"))
        .task(id: "\(areaCode ?? "")|\(l.language.rawValue)") { await load() }
        .sheet(isPresented: $picking) {
            if let gazetteer = gazetteerStore.gazetteer {
                // a quartier is finer than the statistics go: its municipality (or délégation) is used
                AreaPickerView(gazetteer: gazetteer) { entry in
                    areaCode = entry.level == .neighbourhood || entry.level == .sector
                        ? (entry.municipality ?? entry.delegation ?? entry.governorate) : entry.code
                }
            }
        }
    }

    private func load() async {
        stats = nil
        error = nil
        do {
            stats = try await app.api.timeStats(area: areaCode)
        } catch {
            self.error = error
        }
    }

    @ViewBuilder
    private func content(_ s: TimeStats) -> some View {
        Text(l.t("stats.period", s.total, day(s.from), day(s.to))).font(.subheadline).foregroundStyle(Theme.secondary)
        let maxCount = s.cells.compactMap(\.count).max() ?? 0
        ScrollView(.horizontal) {
            Grid(horizontalSpacing: 0, verticalSpacing: 0) {
                GridRow {
                    Color.clear.frame(width: 1, height: 1)
                    ForEach(s.slotStarts, id: \.self) { start in header("\(start)–\(start + 3)h") }
                    header(l.t("stats.total"))
                }
                ForEach(1...7, id: \.self) { weekday in
                    GridRow {
                        Text(weekdayName(weekday)).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.ink)
                            .frame(maxWidth: .infinity, alignment: .leading).padding(8)
                        ForEach(0..<s.slotStarts.count, id: \.self) { slot in
                            let count = s.count(weekday: weekday, slot: slot)
                            Text(count.map(String.init) ?? "<\(s.minCount)")
                                .font(.subheadline.monospacedDigit()).foregroundStyle(.black)
                                .frame(minWidth: 52).padding(.vertical, 10)
                                .background(Theme.error.opacity(count.map { maxCount > 0 ? Double($0) / Double(maxCount) * 0.55 : 0 } ?? 0))
                                .accessibilityLabel("\(weekdayName(weekday)) \(s.slotStarts[slot])–\(s.slotStarts[slot] + 3)h: \(count.map(String.init) ?? l.t("stats.fewer"))")
                        }
                        sum(s.byWeekday.first { $0.weekday == weekday }?.count)
                    }
                }
                GridRow {
                    Text(l.t("stats.total")).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.ink).padding(8)
                    ForEach(s.bySlot, id: \.slot) { sum($0.count) }
                    sum(s.total)
                }
            }
            .background(Theme.surface)
            .environment(\.layoutDirection, l.language.layoutDirection)
        }
        .overlay(RoundedRectangle(cornerRadius: Theme.cardRadius).stroke(Theme.border))
        .accessibilityIdentifier("stats.grid")
        Text(l.t("stats.legend", s.minCount)).font(.footnote).foregroundStyle(Theme.secondary)
        if !s.topTypes.isEmpty {
            Card {
                Text(l.t("stats.topTypes")).font(.headline).foregroundStyle(Theme.ink).accessibilityAddTraits(.isHeader)
                ForEach(Array(s.topTypes.enumerated()), id: \.offset) { i, t in
                    Text("\(i + 1). \(reference.label(t.code)) · \(t.count)").foregroundStyle(Theme.ink)
                }
            }
        }
    }

    private func header(_ text: String) -> some View {
        Text(text).font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary).frame(minWidth: 52).padding(.vertical, 8)
    }

    private func sum(_ count: Int?) -> some View {
        Text(count.map(String.init) ?? "<\(stats?.minCount ?? 5)").font(.subheadline.weight(.semibold).monospacedDigit()).foregroundStyle(Theme.ink)
            .frame(minWidth: 52).padding(.vertical, 10).background(Theme.background)
    }

    /// ISO weekday (1 = Monday) in the app language.
    private func weekdayName(_ weekday: Int) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = l.locale
        return calendar.standaloneWeekdaySymbols[weekday % 7] // symbols start on Sunday
    }

    private func day(_ text: String) -> String {
        (try? Date(text, strategy: Date.ISO8601FormatStyle().year().month().day()))?
            .formatted(Date.FormatStyle(date: .long, time: .omitted, locale: l.locale)) ?? text
    }
}
