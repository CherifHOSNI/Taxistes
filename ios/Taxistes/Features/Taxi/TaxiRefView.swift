import SwiftUI

/// Opens a taxi's page from a report card, which only carries the taxi's id, plate and number: the page is
/// found through the public lookup, so it shows exactly what a search for that taxi would.
struct TaxiRefView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    let ref: TaxiRef

    @State private var taxi: TaxiSummary?
    @State private var missing = false
    @State private var error: Error?

    var body: some View {
        Group {
            if let taxi {
                TaxiDetailView(taxi: taxi)
            } else if missing {
                Text(l.t("taxiRef.missing")).foregroundStyle(Theme.secondary).padding(Theme.gutter)
            } else if let error {
                ErrorBanner(message: l.message(for: error)) { Task { await load() } }.padding(Theme.gutter)
            } else {
                ProgressView().padding(40)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Theme.background)
        .task(id: l.language) { await load() }
    }

    private func load() async {
        do {
            let found = try await app.api.lookupTaxi(plate: ref.plate, number: ref.plate == nil ? ref.taxiNumber : nil)
            taxi = found.matches.first { $0.id == ref.id }
            missing = taxi == nil
            error = nil
        } catch {
            self.error = error
        }
    }
}
