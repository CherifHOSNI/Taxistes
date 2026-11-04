import SwiftUI

/// Report in four steps (mockups 04–07): taxi, type, when & where, review.
struct ReportFlowView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(Session.self) private var session
    @Environment(Outbox.self) private var outbox
    @Environment(\.dismiss) private var dismiss

    @State private var draft: ReportDraft
    @State private var step = 1
    @State private var sending = false
    @State private var error: Error?
    @State private var result: Result?

    enum Result {
        case sent(ReportCreated)
        case queued
    }

    private static let stepCount = 4

    init(prefill: ReportPrefill) {
        _draft = State(initialValue: ReportDraft(prefill: prefill))
        #if DEBUG
        // `-taxistes.debug.step N` with `-taxistes.debug.open report`, for screenshots (see AppModel.openDebugScreen).
        let step = UserDefaults.standard.integer(forKey: "taxistes.debug.step")
        if (1...Self.stepCount).contains(step) { _step = State(initialValue: step) }
        if let location = UserDefaults.standard.string(forKey: "taxistes.debug.location") {
            draft.location = location == "area" ? .area : location == "exact" ? .exact : .approximate
            draft.pin = LatLon(lat: 36.8442, lon: 10.1655)
            draft.areaCode = location == "area" ? "OSM-N1164941677" : nil
            draft.incidentType = "REFUSED_TO_STOP"
        }
        #endif
    }

    var body: some View {
        NavigationStack {
            Group {
                if let result {
                    ReportDoneView(result: result, draft: draft)
                } else {
                    VStack(spacing: 0) {
                        StepProgress(step: step, count: Self.stepCount)
                            .padding(.horizontal, Theme.gutter)
                            .padding(.bottom, 8)
                        ScrollView {
                            VStack(alignment: .leading, spacing: 20) {
                                switch step {
                                case 1: TaxiStepView(draft: draft)
                                case 2: TypeStepView(draft: draft)
                                case 3: WhereStepView(draft: draft)
                                default: ReviewStepView(draft: draft)
                                }
                            }
                            .padding(Theme.gutter)
                        }
                        .scrollDismissesKeyboard(.interactively)
                        footer
                    }
                }
            }
            .background(Theme.background)
            .navigationTitle(result == nil ? l.t(draft.positive ? "report.titlePositive" : "report.title") : "")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    if result == nil {
                        Button(step == 1 ? l.t("common.cancel") : l.t("common.back")) {
                            if step == 1 { dismiss() } else { withAnimation { step -= 1 } }
                        }
                        .accessibilityIdentifier("report.back")
                    }
                }
            }
        }
        .environment(\.locale, l.locale)
        .environment(\.layoutDirection, l.language.layoutDirection)
    }

    private var footer: some View {
        VStack(spacing: 10) {
            if let error {
                ErrorBanner(message: l.message(for: error))
            } else if let problem = blockingProblem {
                Text(problem).font(.footnote).foregroundStyle(Theme.error).frame(maxWidth: .infinity, alignment: .leading)
            }
            if step < Self.stepCount {
                Button(l.t("common.continue")) { withAnimation { step += 1 } }
                    .buttonStyle(.primary)
                    .disabled(blockingProblem != nil)
                    .accessibilityIdentifier("report.continue")
            } else {
                Button {
                    Task { await send() }
                } label: {
                    if sending { ProgressView().tint(Theme.onPrimary) } else { Text(l.t("report.submit.send")) }
                }
                .buttonStyle(.primary)
                .disabled(sending || draft.request == nil || draft.attachments.contains { $0.tooLong || $0.tooLarge })
                .accessibilityIdentifier("report.send")
            }
        }
        .padding(.horizontal, Theme.gutter)
        .padding(.vertical, 12)
        .background(Theme.background)
    }

    /// Why the current step can't be left yet, if anything.
    private var blockingProblem: String? {
        switch step {
        case 1: draft.taxiIsIncomplete ? l.t("report.taxi.incomplete") : draft.taxiMissing ? l.t("report.taxi.required") : nil
        case 2: draft.incidentType == nil ? l.t("report.type.required") : nil
        case 3:
            if !draft.dateIsValid { l.t("report.whenInvalid") }
            else if !draft.locationIsComplete { l.t(draft.location == .area ? "report.where.areaRequired" : "report.where.pinRequired") }
            else if !draft.detailsAreValid { l.t("report.details.required") }
            else { nil }
        default: nil
        }
    }

    private func send() async {
        guard let request = draft.request else { return }
        sending = true
        defer { sending = false }
        do {
            if let created = try await outbox.submit(request) {
                result = .sent(created)
            } else {
                result = .queued
            }
            error = nil
        } catch {
            self.error = error
        }
    }
}

// MARK: - Step 1

struct TaxiStepView: View {
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    @Bindable var draft: ReportDraft

    var body: some View {
        ChoiceBar(options: [(false, l.t("report.kind.negative")), (true, l.t("report.kind.positive"))], selection: $draft.positive)
            .accessibilityIdentifier("report.kind")
        VStack(alignment: .leading, spacing: 6) {
            Text(l.t("report.taxi.title")).font(.title.bold()).foregroundStyle(Theme.ink)
            Text(l.t(draft.positive ? "report.taxi.hintPositive" : "report.taxi.hint")).font(.subheadline).foregroundStyle(Theme.secondary)
        }
        FieldLabel(text: l.t("vehicle.label"), optional: nil)
        ChoiceBar(options: VehicleKind.allCases.map { ($0, l.t("vehicle.\($0.rawValue)")) }, selection: $draft.vehicle)
            .accessibilityIdentifier("report.vehicle")
            // a type of another vehicle (a meter in a louage) is dropped
            .onChange(of: draft.vehicle) { _, kind in
                if let code = draft.incidentType, reference.type(code)?.applies(to: kind) == false { draft.incidentType = nil }
            }
        ChoiceBar(options: [(TaxiIdentifier.plate, l.t("taxi.byPlate")), (.number, l.t("taxi.byNumber"))],
                  selection: $draft.taxiIdentifier)
        switch draft.taxiIdentifier {
        case .plate:
            FieldLabel(text: l.t("taxi.plate"), optional: draft.positive ? nil : l.t("common.optional"))
            PlateField(series: $draft.plateSeries, number: $draft.plateNumber)
            Text(l.t("report.taxi.plateHint")).font(.footnote).foregroundStyle(Theme.secondary)
        case .number:
            FieldLabel(text: l.t("taxi.number"), optional: draft.positive ? nil : l.t("common.optional"))
            TextField(l.t("taxi.numberPlaceholder"), text: $draft.taxiNumber)
                .keyboardType(.numberPad)
                .fieldStyle(invalid: draft.taxiIsIncomplete)
                .accessibilityIdentifier("report.taxiNumber")
            Text(l.t("report.taxi.numberHint")).font(.footnote).foregroundStyle(Theme.secondary)
        }
        if !draft.positive {
            Card {
                Label(l.t("report.taxi.noPlate.title"), systemImage: "info.circle").font(.subheadline.weight(.semibold))
                Text(l.t("report.taxi.noPlate.body")).font(.footnote).foregroundStyle(Theme.secondary)
            }
        }
    }
}

/// `123 تونس 4567`: the series and the number either side of the fixed word, always left to right
/// like the physical plate.
struct PlateField: View {
    @Binding var series: String
    @Binding var number: String

    var body: some View {
        HStack(spacing: 10) {
            // the system placeholder grey is about 2:1 on white: use the secondary text colour
            TextField("", text: $series, prompt: Text("123").foregroundStyle(Theme.secondary))
                .multilineTextAlignment(.center)
                .onChange(of: series) { _, value in series = Plate.digitsOnly(value, max: 3) }
                .accessibilityIdentifier("plate.series")
            Text("تونس")
                .font(.title3.weight(.semibold))
                .foregroundStyle(.white)
                .padding(.horizontal, 12)
                .frame(maxHeight: .infinity)
                .background(Color.black, in: .rect(cornerRadius: 6))
                .accessibilityLabel("TU")
            TextField("", text: $number, prompt: Text("4567").foregroundStyle(Theme.secondary))
                .multilineTextAlignment(.center)
                .onChange(of: number) { _, value in number = Plate.digitsOnly(value, max: 4) }
                .accessibilityIdentifier("plate.number")
        }
        .font(.system(.title3, design: .monospaced).weight(.semibold))
        .keyboardType(.numberPad)
        .padding(6)
        .frame(minHeight: 58)
        .background(Theme.surface, in: .rect(cornerRadius: Theme.controlRadius))
        .overlay(RoundedRectangle(cornerRadius: Theme.controlRadius).stroke(Theme.ink, lineWidth: 2))
        .environment(\.layoutDirection, .leftToRight)
    }
}

// MARK: - Step 2

struct TypeStepView: View {
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    @Bindable var draft: ReportDraft

    var body: some View {
        Text(l.t(draft.positive ? "report.type.titlePositive" : "report.type.title")).font(.title.bold()).foregroundStyle(Theme.ink)
        if reference.incidentTypes.isEmpty {
            if let error = reference.error {
                ErrorBanner(message: l.message(for: error)) { Task { await reference.load(for: l.language, force: true) } }
            } else {
                ProgressView().frame(maxWidth: .infinity)
            }
        }
        VStack(spacing: 10) {
            ForEach((draft.positive ? reference.positiveTypes : reference.negativeTypes).filter { $0.applies(to: draft.vehicle) }) { type in
                let selected = draft.incidentType == type.code
                Button {
                    draft.incidentType = type.code
                } label: {
                    HStack(alignment: .top, spacing: 12) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(type.label).font(.body.weight(.semibold)).foregroundStyle(Theme.ink)
                            if let description = type.description {
                                Text(description).font(.footnote).foregroundStyle(Theme.secondary)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        if type.isPositive {
                            Image(systemName: "hand.thumbsup.fill").foregroundStyle(Theme.good).frame(width: 24, height: 24)
                        } else {
                            SeverityBadge(level: type.severity)
                        }
                    }
                    .padding(14)
                    .background(Theme.surface, in: .rect(cornerRadius: Theme.cardRadius))
                    .overlay(RoundedRectangle(cornerRadius: Theme.cardRadius)
                        .stroke(selected ? Theme.primary : Theme.border, lineWidth: selected ? 2.5 : 1))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selected ? .isSelected : [])
                .accessibilityIdentifier("type.\(type.code)")
            }
        }
        if !draft.positive {
            Text(l.t("report.type.severityHint")).font(.footnote).foregroundStyle(Theme.secondary)
        }
    }
}

// MARK: - Step 4

struct ReviewStepView: View {
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    @Environment(GazetteerStore.self) private var gazetteer
    @Environment(Session.self) private var session
    @Environment(Outbox.self) private var outbox
    let draft: ReportDraft

    var body: some View {
        Text(l.t("report.review.title")).font(.title.bold()).foregroundStyle(Theme.ink)
        Card {
            section(l.t("report.review.taxi"), taxi)
            Divider()
            section(l.t("report.review.incident"), draft.incidentType.map(reference.label) ?? "—")
            Divider()
            section(l.t("report.review.whenWhere"), "\(l.dateTime(draft.occurredAt)) · \(LocationSummary.text(draft, gazetteer.gazetteer, l))")
            if !draft.details.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Divider()
                section(l.t("report.details.label"), draft.details)
            }
        }
        Label(session.isSignedIn ? l.t("report.submit.linked") : l.t("report.submit.anonymous"),
              systemImage: session.isSignedIn ? "person.crop.circle.badge.checkmark" : "eye.slash")
            .font(.footnote).foregroundStyle(Theme.secondary)
        if !draft.details.isEmpty {
            Label(l.t("report.details.hint"), systemImage: "lock")
                .font(.footnote).foregroundStyle(Theme.secondary)
        }
        EvidencePickerSection(draft: draft)
    }

    private var taxi: String {
        if let plate = draft.plate { return Plate.display(Plate.normalize(plate) ?? plate) }
        if let number = draft.number { return l.t("taxi.numberShort", number) }
        return l.t("report.review.noTaxi")
    }

    private func section(_ title: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title.uppercased(with: l.locale)).font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
            Text(value).font(.body).foregroundStyle(Theme.ink)
        }
    }
}

/// "Ariana Médina, Ariana (~100 m)" for the review and the confirmation.
enum LocationSummary {
    static func text(_ draft: ReportDraft, _ gazetteer: Gazetteer?, _ l: Localizer) -> String {
        let precision = l.t("report.where.short.\(draft.location)")
        var place: String?
        if draft.location == .area, let entry = gazetteer?[draft.areaCode] {
            place = PlaceName.of(gazetteer!.placement(of: entry), l.language)
        } else if let pin = draft.pin, let placement = gazetteer?.locate(pin) {
            place = PlaceName.of(placement, l.language)
        }
        guard draft.location != .none else { return precision }
        return [place, "(\(precision))"].compactMap { $0 }.joined(separator: " ")
    }
}

enum PlaceName {
    /// The finest area, then its governorate when different.
    static func of(_ placement: Gazetteer.Placement, _ language: AppLanguage) -> String {
        var names = [placement.area.name(language)]
        if let municipality = placement.municipality, municipality != placement.area, placement.area.level == .neighbourhood {
            names.append(municipality.name(language))
        }
        if let governorate = placement.governorate, governorate != placement.area {
            names.append(governorate.name(language))
        }
        return names.joined(separator: language.listSeparator)
    }
}

// MARK: - Done

struct ReportDoneView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(Session.self) private var session
    @Environment(\.dismiss) private var dismiss
    let result: ReportFlowView.Result
    let draft: ReportDraft
    @State private var help: HelpPage?
    @State private var summaryFile: PDFFile?
    @State private var summaryName = ""
    @State private var summarySaved: Bool?

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                switch result {
                case .sent(let created):
                    Image(systemName: "checkmark.circle.fill").font(.system(size: 64)).foregroundStyle(Theme.success)
                    Text(l.t(draft.positive ? "report.done.titlePositive" : "report.done.title"))
                        .font(.title2.bold()).foregroundStyle(Theme.ink).multilineTextAlignment(.center)
                    Text(created.status != .published ? l.t("report.done.pending")
                         : draft.positive ? l.t("report.done.publishedPositive")
                         : created.locationMode == nil ? l.t("report.done.publishedNoPlace") : l.t("report.done.published"))
                        .font(.body).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                    if let area = created.area {
                        Text(l.t("report.done.area", [area.name, created.governorate?.name].compactMap { $0 }
                            .reduce(into: [String]()) { if !$0.contains($1) { $0.append($1) } }.joined(separator: ", ")))
                            .font(.subheadline).foregroundStyle(Theme.ink)
                    }
                    if !(created.maskedData ?? []).isEmpty {
                        // the text keeps the ink colour: orange on white is below 4.5:1
                        Label { Text(l.t("report.done.masked")).foregroundStyle(Theme.ink) } icon: {
                            Image(systemName: "eye.slash").foregroundStyle(Theme.warning)
                        }
                        .font(.subheadline).multilineTextAlignment(.center)
                    }
                    Text(session.isSignedIn ? l.t("report.done.linked") : l.t("report.done.anonymous"))
                        .font(.footnote).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                    EvidenceProgressSection(attachments: draft.attachments, report: created)
                case .queued:
                    Image(systemName: "tray.and.arrow.up.fill").font(.system(size: 56)).foregroundStyle(Theme.warning)
                    Text(l.t("report.queued.title")).font(.title2.bold()).foregroundStyle(Theme.ink)
                    Text(l.t("report.queued.body")).font(.body).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                    // the upload right comes with the server's answer: files can't wait in the outbox
                    if !draft.attachments.isEmpty {
                        Text(l.t("evidence.offline")).font(.footnote).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                    }
                }
                VStack(spacing: 10) {
                    Button(l.t("common.done")) { dismiss() }
                        .buttonStyle(.primary)
                        .accessibilityIdentifier("report.done")
                    if session.isSignedIn, case .sent = result {
                        Button(l.t("report.done.myReports")) {
                            app.tab = .profile
                            dismiss()
                        }
                        .buttonStyle(.secondary)
                    }
                    if case .sent(let created) = result, !draft.positive {
                        Button {
                            let summary = ReportSummary(created: created, draft: draft,
                                typeLabel: app.reference.label(draft.incidentType ?? ""), language: l.language)
                            summaryFile = PDFFile(data: ReportSummaryPDF.data(summary, l))
                            summaryName = summary.fileName
                            summarySaved = nil
                        } label: {
                            Label(l.t("summary.save"), systemImage: "arrow.down.doc")
                        }
                        .buttonStyle(.secondary)
                        .accessibilityIdentifier("report.summary")
                        Text(l.t("summary.hint")).font(.footnote).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                        if let summarySaved {
                            Text(l.t(summarySaved ? "summary.saved" : "summary.failed")).font(.footnote).foregroundStyle(Theme.ink)
                        }
                        Text(l.t("report.done.help")).font(.footnote).foregroundStyle(Theme.secondary).padding(.top, 8)
                        HStack(spacing: 12) {
                            Button(l.t("help.emergency")) { help = .emergency }.buttonStyle(.secondary)
                            Button(l.t("help.rights")) { help = .rights }.buttonStyle(.secondary)
                        }
                    }
                }
                .padding(.top, 12)
            }
            .padding(Theme.gutter)
            .padding(.top, 40)
        }
        .accessibilityIdentifier("report.result")
        // the PDF exists only in memory until the user picks where to save it
        .fileExporter(isPresented: Binding(get: { summaryFile != nil }, set: { if !$0 { summaryFile = nil } }),
                      document: summaryFile, contentType: .pdf, defaultFilename: summaryName) { outcome in
            if case .failure(let error as CocoaError) = outcome, error.code == .userCancelled { return }
            summarySaved = (try? outcome.get()) != nil
        }
        .sheet(item: $help) { page in
            NavigationStack {
                switch page {
                case .emergency: EmergencyView()
                case .rights: RightsView()
                }
            }
            .environment(\.locale, l.locale)
            .environment(\.layoutDirection, l.language.layoutDirection)
        }
    }

    private enum HelpPage: String, Identifiable {
        case emergency, rights
        var id: String { rawValue }
    }
}
