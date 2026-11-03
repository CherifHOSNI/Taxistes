import SwiftUI

struct RootView: View {
    @Environment(AppModel.self) private var model
    @Environment(Localizer.self) private var l
    @Environment(\.scenePhase) private var scenePhase
    @State private var languageChosen = false

    var body: some View {
        @Bindable var model = model
        Group {
            if !l.hasChosenLanguage && !languageChosen {
                LanguageChoiceView { languageChosen = true }
            } else if !model.hasOnboarded {
                OnboardingView { model.hasOnboarded = true }
            } else {
                MainTabView()
            }
        }
        // Rebuilt on a language change: UIKit-backed views (tab and navigation bars, lists, text fields) keep
        // the direction they were created with, so French after Arabic stayed laid out right to left.
        .id(l.language)
        .environment(\.locale, l.locale)
        .environment(\.layoutDirection, l.language.layoutDirection)
        .tint(Theme.ink)
        .fullScreenCover(item: $model.reportPrefill) { prefill in
            ReportFlowView(prefill: prefill)
                .environment(\.locale, l.locale)
                .environment(\.layoutDirection, l.language.layoutDirection)
        }
        .task {
            #if DEBUG
            model.openDebugScreen()
            #endif
            await model.start()
        }
        .task(id: l.language) { await model.reference.load(for: l.language) }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { Task { await model.outbox.flush() } }
        }
    }
}

struct MainTabView: View {
    @Environment(AppModel.self) private var model
    @Environment(Localizer.self) private var l

    var body: some View {
        @Bindable var model = model
        TabView(selection: $model.tab) {
            NavigationStack { HomeView() }
                .tabItem { Label(l.t("nav.home"), systemImage: "house") }
                .tag(AppModel.Tab.home)
            MapScreen()
                .tabItem { Label(l.t("nav.map"), systemImage: "map") }
                .tag(AppModel.Tab.map)
            NavigationStack { TaxiSearchView() }
                .tabItem { Label(l.t("nav.search"), systemImage: "magnifyingglass") }
                .tag(AppModel.Tab.search)
            NavigationStack { ProfileView() }
                .tabItem { Label(l.t("nav.profile"), systemImage: "person.crop.circle") }
                .tag(AppModel.Tab.profile)
        }
    }
}
