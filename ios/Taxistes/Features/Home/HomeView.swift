import SwiftUI

/// Landing tab: the 3 best and the 3 worst taxis, and the two ways to report.
struct HomeView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @State private var ranking: TaxiRanking?
    @State private var error: Error?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text(l.t("home.title")).font(.title.bold()).foregroundStyle(Theme.ink)
                Text(l.t("home.lead")).font(.subheadline).foregroundStyle(Theme.secondary)
                Button { app.startReport() } label: {
                    Label(l.t("home.reportProblem"), systemImage: "plus")
                }
                .buttonStyle(.primary)
                .accessibilityIdentifier("home.report")
                Button { app.startReport(ReportPrefill(positive: true)) } label: {
                    Label(l.t("home.praise"), systemImage: "hand.thumbsup.fill").frame(maxWidth: .infinity)
                }
                .padding(.vertical, 14)
                .background(Theme.good, in: .rect(cornerRadius: Theme.controlRadius))
                .foregroundStyle(.white)
                .font(.body.weight(.semibold))
                .accessibilityIdentifier("home.praise")
                HStack(spacing: 10) {
                    Button { app.showEmergency = true } label: {
                        Label(l.t("help.emergency"), systemImage: "phone.fill").frame(maxWidth: .infinity)
                    }
                    .padding(.vertical, 12)
                    .foregroundStyle(Theme.errorText)
                    .font(.body.weight(.semibold))
                    .overlay(RoundedRectangle(cornerRadius: Theme.controlRadius).stroke(Theme.error, lineWidth: 1.5))
                    .accessibilityIdentifier("home.emergency")
                    NavigationLink { RightsView() } label: {
                        Label(l.t("help.rights"), systemImage: "book.closed").frame(maxWidth: .infinity)
                    }
                    .padding(.vertical, 12)
                    .foregroundStyle(Theme.ink)
                    .font(.body.weight(.semibold))
                    .overlay(RoundedRectangle(cornerRadius: Theme.controlRadius).stroke(Theme.border, lineWidth: 1.5))
                    .accessibilityIdentifier("home.rights")
                }
                NavigationLink { StatsView() } label: {
                    Label(l.t("stats.link"), systemImage: "clock").frame(maxWidth: .infinity)
                }
                .buttonStyle(.secondary)
                .accessibilityIdentifier("home.stats")

                if let error {
                    ErrorBanner(message: l.message(for: error)) { Task { await load() } }
                }
                list(l.t("home.best.title"), l.t("home.best.hint"), Theme.good, ranking?.best)
                list(l.t("home.worst.title"), l.t("home.worst.hint"), Theme.error, ranking?.worst)
                Label(l.t("home.method"), systemImage: "info.circle").font(.footnote).foregroundStyle(Theme.secondary)
            }
            .padding(Theme.gutter)
        }
        .background(Theme.background)
        .navigationDestination(for: TaxiSummary.self) { TaxiDetailView(taxi: $0) }
        .navigationDestination(isPresented: Binding(get: { app.showEmergency }, set: { app.showEmergency = $0 })) {
            EmergencyView(onReport: { app.startReport() })
        }
        .refreshable { await load() }
        .task(id: l.language) { await load() }
    }

    private func load() async {
        do {
            ranking = try await app.api.taxiRanking()
            error = nil
        } catch {
            self.error = error
        }
    }

    @ViewBuilder
    private func list(_ title: String, _ hint: String, _ color: Color, _ taxis: [TaxiSummary]?) -> some View {
        Card {
            Text(title).font(.title3.bold()).foregroundStyle(color)
            Text(hint).font(.footnote).foregroundStyle(Theme.secondary)
            if let taxis {
                if taxis.isEmpty {
                    Text(l.t("home.empty")).font(.subheadline).foregroundStyle(Theme.secondary)
                }
                ForEach(Array(taxis.enumerated()), id: \.element.id) { index, taxi in
                    NavigationLink(value: taxi) { row(index + 1, taxi, color) }
                        .buttonStyle(.plain)
                    if index < taxis.count - 1 { Divider() }
                }
            } else if error == nil {
                ProgressView().frame(maxWidth: .infinity)
            }
        }
    }

    private func row(_ rank: Int, _ taxi: TaxiSummary, _ color: Color) -> some View {
        HStack(spacing: 12) {
            // ink on the light tint: the tint's own colour on it stays below the iOS audit's threshold
            Text("\(rank)").font(.subheadline.bold()).foregroundStyle(Theme.ink)
                .frame(width: 30, height: 30).background(color.opacity(0.15), in: .circle)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(TaxiDetailView.title(taxi, l)).font(.headline.monospaced()).foregroundStyle(Theme.ink)
                        .environment(\.layoutDirection, .leftToRight)
                    if taxi.liked == true { LikedBadge(compact: true) }
                }
                if let governorate = taxi.governorate {
                    Text(governorate.name).font(.footnote).foregroundStyle(Theme.secondary)
                }
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 4) {
                shareBar(taxi)
                Text("+\(taxi.positiveReports ?? 0) · −\(taxi.negativeReports ?? 0)").font(.footnote.monospacedDigit())
                    .foregroundStyle(Theme.ink)
                    .environment(\.layoutDirection, .leftToRight)
            }
        }
        .padding(.vertical, 6)
        .contentShape(.rect)
        .accessibilityElement(children: .combine)
    }

    /// Share of positive reports: blue on red.
    private func shareBar(_ taxi: TaxiSummary) -> some View {
        let share = CGFloat(taxi.positiveReports ?? 0) / CGFloat(max(taxi.totalReports, 1))
        return ZStack(alignment: .leading) {
            Capsule().fill(Theme.error.opacity(0.6))
            Capsule().fill(Theme.good).frame(width: 64 * share)
        }
        .frame(width: 64, height: 6)
    }
}
