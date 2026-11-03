import Foundation
import Observation

/// Builds the app's services once and holds cross-screen navigation state.
@Observable
final class AppModel {
    enum Tab: Hashable { case home, map, search, profile }

    var tab: Tab = .home
    /// Non-nil while the report flow is shown; carries an optional taxi to pre-fill.
    var reportPrefill: ReportPrefill?
    /// The home tab's emergency screen (also opened by `-taxistes.debug.open emergency`).
    var showEmergency = false
    /// Search requested from elsewhere (map search bar).
    var searchFocusRequest = 0
    /// The view the map was left on, so it reopens there (after a report card, another tab, a rebuilt screen).
    @ObservationIgnored var mapCamera: MapCamera?

    var hasOnboarded: Bool {
        didSet { UserDefaults.standard.set(hasOnboarded, forKey: "taxistes.onboarded") }
    }

    @ObservationIgnored let localizer: Localizer
    @ObservationIgnored let api: APIClient
    @ObservationIgnored let session: Session
    @ObservationIgnored let gazetteer: GazetteerStore
    @ObservationIgnored let reference: ReferenceData
    @ObservationIgnored let outbox: Outbox
    @ObservationIgnored let taxiHistory: TaxiHistory
    @ObservationIgnored let rights: RightsStore
    @ObservationIgnored private let attestor = AppAttestor()

    init(config: AppConfig = .current) {
        let localizer = Localizer()
        let api = APIClient(baseURL: config.apiBaseURL, installId: InstallId.current()) { [localizer] in
            MainActor.assumeIsolated { localizer.language.apiCode }
        }
        self.localizer = localizer
        self.api = api
        #if DEBUG
        // `-taxistes.debug.signedOut YES`: UI tests start without an account (the Keychain survives reinstalls).
        if UserDefaults.standard.bool(forKey: "taxistes.debug.signedOut") { IdentityStore().clear() }
        #endif
        session = Session(api: api)
        gazetteer = GazetteerStore(api: api)
        reference = ReferenceData(api: api)
        outbox = Outbox(api: api)
        taxiHistory = TaxiHistory()
        rights = RightsStore(api: api)
        hasOnboarded = UserDefaults.standard.bool(forKey: "taxistes.onboarded")
        api.attestor = attestor
    }

    func start() async {
        outbox.startMonitoring()
        async let types: Void = reference.load(for: localizer.language)
        async let areas: Void = gazetteer.start()
        async let queued: Void = outbox.flush()
        _ = await (types, areas, queued)
    }

    func startReport(_ prefill: ReportPrefill = ReportPrefill()) {
        reportPrefill = prefill
    }

    #if DEBUG
    /// `-taxistes.debug.open report|search|profile`: opens a screen at launch, for screenshots
    /// on a simulator where UI automation isn't available. Not compiled into Release builds.
    func openDebugScreen() {
        switch UserDefaults.standard.string(forKey: "taxistes.debug.open") {
        case "report": startReport(ReportPrefill(plate: "123TU4567"))
        case "praise": startReport(ReportPrefill(positive: true))
        case "map": tab = .map
        case "search": tab = .search
        case "profile": tab = .profile
        case "emergency": showEmergency = true
        default: break
        }
    }
    #endif
}

/// What the report flow can start with (e.g. "report this taxi" from a taxi page).
struct ReportPrefill: Identifiable, Hashable {
    var id = UUID()
    var plate: String?
    var taxiNumber: String?
    var governorate: String?
    /// Praise for a good taxi rather than a problem.
    var positive = false
    /// The kind of the taxi the report is about, when known (from its page).
    var vehicle: VehicleKind? = nil
}
