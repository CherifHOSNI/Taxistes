import SwiftUI

/// Aggregated page of one taxi (mockup 09). Never shows free text, reporters or exact places.
struct TaxiDetailView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    let taxi: TaxiSummary

    static func title(_ taxi: TaxiSummary, _ l: Localizer) -> String {
        if let plate = taxi.plate { return Plate.display(plate) }
        return l.t("taxi.numberShort", taxi.taxiNumber ?? "?")
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 6) {
                    Text(Self.title(taxi, l))
                        .font(.system(size: 32, weight: .bold, design: .monospaced))
                        .foregroundStyle(Theme.ink)
                        .environment(\.layoutDirection, .leftToRight)
                        .frame(maxWidth: .infinity, alignment: l.language == .ar ? .trailing : .leading)
                    Text(subtitle).font(.subheadline).foregroundStyle(Theme.secondary)
                }
                HStack(spacing: 12) {
                    stat("\(taxi.totalReports)", l.t("taxi.stat.reports"), Theme.ink)
                    stat("\(taxi.positiveReports ?? 0)", l.t("taxi.stat.positive"), Theme.good)
                    stat("\(taxi.negativeReports ?? taxi.totalReports)", l.t("taxi.stat.negative"), Theme.error)
                }
                Card {
                    Text(l.t("taxi.byType")).font(.headline).foregroundStyle(Theme.ink)
                    ForEach(byType, id: \.code) { item in
                        let type = reference.type(item.code)
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(type?.label ?? item.code).font(.subheadline).foregroundStyle(Theme.ink)
                                Spacer()
                                Text("\(item.count)").font(.subheadline.monospacedDigit().weight(.semibold)).foregroundStyle(Theme.ink)
                            }
                            GeometryReader { geo in
                                ZStack(alignment: .leading) {
                                    Capsule().fill(Theme.border)
                                    Capsule().fill(type?.isPositive == true ? Theme.good : Theme.severity(type?.severity ?? 3))
                                        .frame(width: geo.size.width * CGFloat(item.count) / CGFloat(max(taxi.totalReports, 1)))
                                }
                            }
                            .frame(height: 8)
                        }
                        .accessibilityElement(children: .combine)
                    }
                }
                if let counts = taxi.reliability {
                    Label(l.t("taxi.reliability", counts.high, counts.medium, counts.low) + " · "
                          + l.t("taxi.weightedShare", Int(((taxi.weightedPositiveShare ?? 0) * 100).rounded())),
                          systemImage: "checkmark.seal")
                        .font(.subheadline).foregroundStyle(Theme.secondary)
                }
                if let first = taxi.firstReportedAt, let last = taxi.lastReportedAt {
                    Label(l.t("taxi.period", l.day(first), l.day(last)), systemImage: "calendar")
                        .font(.subheadline).foregroundStyle(Theme.secondary)
                }
                Label(l.t("taxi.disclaimer"), systemImage: "info.circle")
                    .font(.footnote).foregroundStyle(Theme.secondary)
                Button {
                    app.startReport(ReportPrefill(plate: taxi.plate, taxiNumber: taxi.plate == nil ? taxi.taxiNumber : nil))
                } label: {
                    Label(l.t("taxi.reportThis"), systemImage: "plus")
                }
                .buttonStyle(.primary)
                Button {
                    app.startReport(ReportPrefill(plate: taxi.plate, taxiNumber: taxi.plate == nil ? taxi.taxiNumber : nil,
                                                  governorate: taxi.governorate?.code, positive: true))
                } label: {
                    Label(l.t("taxi.praiseThis"), systemImage: "hand.thumbsup")
                }
                .buttonStyle(.secondary)
            }
            .padding(Theme.gutter)
        }
        .background(Theme.background)
        .navigationBarTitleDisplayMode(.inline)
    }

    private var subtitle: String {
        var parts: [String] = []
        if let governorate = taxi.governorate { parts.append(governorate.name) }
        if let number = taxi.taxiNumber, taxi.plate != nil { parts.append(l.t("taxi.numberShort", number)) }
        if let first = taxi.firstReportedAt { parts.append(l.t("taxi.firstSeen", l.monthYear(first))) }
        return parts.joined(separator: " · ")
    }

    private var byType: [(code: String, count: Int)] {
        taxi.byIncidentType.filter { $0.value > 0 }.map { ($0.key, $0.value) }.sorted { $0.count > $1.count }
    }

    private func stat(_ value: String, _ label: String, _ color: Color) -> some View {
        Card {
            Text(value).font(.system(size: 34, weight: .bold)).foregroundStyle(color)
            Text(label).font(.subheadline).foregroundStyle(Theme.secondary)
        }
    }
}
