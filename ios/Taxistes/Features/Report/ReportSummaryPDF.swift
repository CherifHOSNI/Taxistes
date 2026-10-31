import SwiftUI
import UniformTypeIdentifiers

/// What the reporter sent, kept as typed: the description is their own text, before the server removed contact
/// data from the stored copy. Never the account or pseudonym.
struct ReportSummary: Sendable {
    var id: UUID
    var sentAt: Date
    var typeLabel: String
    var occurredAt: Date
    var plate: String?
    var taxiNumber: String?
    var place: String?
    var locationMode: LocationMode?
    var description: String

    @MainActor
    init(created: ReportCreated, draft: ReportDraft, typeLabel: String, language: AppLanguage) {
        id = created.id
        sentAt = created.createdAt
        self.typeLabel = typeLabel
        occurredAt = draft.occurredAt
        // in Arabic the right-to-left page lays "123 تونس 4567" out as on the plate
        plate = draft.plate.map { language == .ar ? $0.replacingOccurrences(of: "TU", with: "تونس") : $0 }
        taxiNumber = draft.number
        let names = [created.area?.name, created.governorate?.name].compactMap { $0 }
        place = names.isEmpty ? nil : names.reduce(into: [String]()) { if !$0.contains($1) { $0.append($1) } }
            .joined(separator: language.listSeparator)
        locationMode = created.locationMode
        description = draft.details.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var fileName: String { "taxistes-\(id.uuidString.prefix(8).lowercased())" }
}

/// Renders the summary as a one-page A4 PDF on the device, vector text shaped by the system (Arabic included).
/// No QR code or signature (decision of 2026-10-31). The 1000-character description limit keeps it on one page.
enum ReportSummaryPDF {
    static let pageSize = CGSize(width: 595, height: 842)

    @MainActor
    static func data(_ summary: ReportSummary, _ l: Localizer) -> Data {
        let page = ReportSummaryPage(summary: summary, l: l, generatedAt: .now)
            .frame(width: pageSize.width, height: pageSize.height, alignment: .top)
            .environment(\.layoutDirection, l.language.layoutDirection)
            .environment(\.locale, l.locale)
        let renderer = ImageRenderer(content: page)
        let data = NSMutableData()
        var box = CGRect(origin: .zero, size: pageSize)
        guard let consumer = CGDataConsumer(data: data as CFMutableData),
              let context = CGContext(consumer: consumer, mediaBox: &box, nil) else { return Data() }
        renderer.render { _, draw in
            context.beginPDFPage(nil)
            draw(context)
            context.endPDFPage()
            context.closePDF()
        }
        return data as Data
    }
}

/// The PDF handed to the system's "Save to Files" sheet.
struct PDFFile: FileDocument {
    static let readableContentTypes: [UTType] = [.pdf]
    var data: Data

    init(data: Data) {
        self.data = data
    }

    init(configuration: ReadConfiguration) throws {
        data = configuration.file.regularFileContents ?? Data()
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}

/// The page itself, laid out for paper: black on white whatever the phone's appearance.
private struct ReportSummaryPage: View {
    let summary: ReportSummary
    let l: Localizer
    let generatedAt: Date

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: "Taxistes").font(.system(size: 11, weight: .heavy))
                Text(l.t("summary.title")).font(.system(size: 20, weight: .bold))
            }
            Rectangle().frame(height: 1.5)
            Grid(alignment: .leading, horizontalSpacing: 18, verticalSpacing: 7) {
                row("summary.reference", summary.id.uuidString.lowercased(), leftToRight: true)
                row("summary.sentAt", date(summary.sentAt))
                row("summary.type", summary.typeLabel)
                row("summary.occurredAt", date(summary.occurredAt))
                row("summary.plate", summary.plate ?? l.t("summary.notGiven"))
                row("summary.taxiNumber", summary.taxiNumber ?? l.t("summary.notGiven"))
                row("summary.place", place)
            }
            Text(l.t("summary.description")).font(.system(size: 12, weight: .bold)).padding(.top, 4)
            Text(summary.description.isEmpty ? l.t("summary.notGiven") : summary.description)
                .font(.system(size: 11))
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(10)
                .border(Color.gray, width: 0.75)
            Text(l.t("summary.notComplaint")).font(.system(size: 9.5)).padding(.top, 8)
            Text(l.t("summary.generated", date(generatedAt))).font(.system(size: 9.5))
        }
        .foregroundStyle(.black)
        .fixedSize(horizontal: false, vertical: true)
        .padding(50)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(.white)
    }

    private var place: String {
        guard let place = summary.place else { return l.t("summary.notGiven") }
        guard let mode = summary.locationMode else { return place }
        let key = switch mode {
        case .exact: "report.where.mode.exact"
        case .approximate: "report.where.mode.approximate"
        case .area: "report.where.mode.area"
        }
        return "\(place) (\(l.t(key)))"
    }

    private func date(_ value: Date) -> String {
        value.formatted(Date.FormatStyle(date: .abbreviated, time: .shortened, locale: l.locale))
    }

    private func row(_ key: String, _ value: String, leftToRight: Bool = false) -> some View {
        GridRow {
            Text(l.t(key)).font(.system(size: 10.5, weight: .semibold))
            Text(value).font(.system(size: 11.5, design: leftToRight ? .monospaced : .default))
                .environment(\.layoutDirection, leftToRight ? .leftToRight : l.language.layoutDirection)
        }
    }
}
