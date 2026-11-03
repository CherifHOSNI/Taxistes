import Foundation
import Testing
@testable import Taxistes

struct EvidenceTests {
    @Test func limitsFollowTheServer() {
        #expect(Attachment.tooLong(.video, 31))
        #expect(!Attachment.tooLong(.video, 30.3))
        #expect(Attachment.tooLarge(.document, 6 * 1024 * 1024))
        // photos are re-encoded and videos re-exported, so their original size doesn't matter
        #expect(!Attachment.tooLarge(.photo, 40 * 1024 * 1024))
    }

    @Test func originalPhotosAreRecognisedSoTheyCanBeSentAsTheyAre() {
        #expect(EvidenceFiles.photoType(Data([0xFF, 0xD8, 0xFF, 0xE1] + [UInt8](repeating: 0, count: 8))) == "image/jpeg")
        let heic = Data([0, 0, 0, 24] + Array("ftypheic".utf8) + [0, 0, 0, 0])
        #expect(EvidenceFiles.photoType(heic) == "image/heic")
        #expect(EvidenceFiles.photoType(Data(Array("GIF89a......".utf8))) == nil)
    }

    @Test func aNewReportMayCarryAnUploadRight() throws {
        let json = #"{"id":"6f1c2c1e-0d5b-4a43-9b8e-1f2d3c4b5a69","status":"PUBLISHED","createdAt":"2026-11-03T10:00:00Z","maskedData":[],"evidenceUpload":{"token":"tok-1","expiresAt":"2026-11-04T10:00:00Z","maxFiles":3}}"#
        let created = try JSONCoding.decoder().decode(ReportCreated.self, from: Data(json.utf8))
        #expect(created.evidenceUpload?.token == "tok-1")
        #expect(created.evidenceUpload?.maxFiles == 3)
    }
}
