import CoreGraphics
import Foundation
import Testing
import UIKit
@testable import Taxistes

/// The PDF summary is a real one-page A4 PDF in French and in Tunisian, even with the longest description. A
/// picture of each page is written to the temporary directory (path printed) to look at the Arabic layout.
@MainActor
struct ReportSummaryPDFTests {
    private func summary(_ language: AppLanguage, details: String) -> ReportSummary {
        let draft = ReportDraft()
        draft.plateSeries = "123"
        draft.plateNumber = "4567"
        draft.incidentType = "REFUSED_TO_STOP"
        draft.occurredAt = Date(timeIntervalSince1970: 1_793_469_000)
        draft.details = details
        let created = ReportCreated(id: UUID(uuidString: "9FD59E75-8B62-4283-A154-2F9B9B3FC8CD")!, status: .published,
            locationMode: .approximate, area: nil, governorate: nil, createdAt: Date(timeIntervalSince1970: 1_793_469_706),
            maskedData: nil)
        return ReportSummary(created: created, draft: draft, typeLabel: "Refus", language: language)
    }

    private func localizer(_ language: AppLanguage) -> Localizer {
        let l = Localizer(defaults: UserDefaults(suiteName: "summary-pdf-\(language.rawValue)")!)
        l.language = language
        return l
    }

    @Test(arguments: [AppLanguage.fr, .ar])
    func onePageA4(_ language: AppLanguage) throws {
        let details = String(repeating: language == .ar ? "رفض يهزّني من المحطة. " : "Il a refusé de me prendre. ", count: 40)
        let s = summary(language, details: String(details.prefix(ReportDraft.detailsLimit)))
        let data = ReportSummaryPDF.data(s, localizer(language))
        #expect(data.prefix(4) == Data("%PDF".utf8))

        let pdf = try #require(CGPDFDocument(CGDataProvider(data: data as CFData)!))
        #expect(pdf.numberOfPages == 1)
        let page = try #require(pdf.page(at: 1))
        #expect(page.getBoxRect(.mediaBox).size == ReportSummaryPDF.pageSize)

        let image = UIGraphicsImageRenderer(size: ReportSummaryPDF.pageSize).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(origin: .zero, size: ReportSummaryPDF.pageSize))
            context.cgContext.translateBy(x: 0, y: ReportSummaryPDF.pageSize.height)
            context.cgContext.scaleBy(x: 1, y: -1)
            context.cgContext.drawPDFPage(page)
        }
        let file = FileManager.default.temporaryDirectory.appending(path: "summary-\(language.rawValue).png")
        try image.pngData()?.write(to: file)
        print("summary picture: \(file.path)")
    }

    @Test func arabicPlateUsesTheArabicWord() {
        #expect(summary(.ar, details: "").plate == "123 تونس 4567")
        #expect(summary(.fr, details: "").plate == "123 TU 4567")
    }
}
