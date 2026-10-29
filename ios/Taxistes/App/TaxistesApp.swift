import SwiftUI

@main
struct TaxistesApp: App {
    @State private var model = AppModel()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model)
                .environment(model.localizer)
                .environment(model.session)
                .environment(model.gazetteer)
                .environment(model.reference)
                .environment(model.outbox)
                .environment(model.taxiHistory)
        }
    }
}
