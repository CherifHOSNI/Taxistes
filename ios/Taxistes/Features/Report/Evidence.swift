import AVFoundation
import ImageIO
import CoreTransferable
import Foundation
import Observation
import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Same limits as the server's defaults (Phase 14).
nonisolated enum EvidenceLimits {
    static let maxFiles = 3
    static let maxPhotoBytes = 5 * 1024 * 1024
    static let maxDocumentBytes = 5 * 1024 * 1024
    static let maxVideoBytes = 30 * 1024 * 1024
    static let maxVideoSeconds = 30.0
    /// A phone that stops at 30 s may write 30.03 s; the server allows the same.
    static let videoTolerance = 0.5
    static let photoMaxSide: CGFloat = 2048
}

nonisolated enum EvidenceKind: Sendable { case photo, video, document }

/// A file picked by the passenger, copied into the app's temporary folder until it is sent.
@Observable
final class Attachment: Identifiable {
    enum State: Equatable { case waiting, preparing, uploading, sent, failed(String?) }

    let id = UUID()
    let kind: EvidenceKind
    let name: String
    let file: URL
    let sizeBytes: Int
    let durationSeconds: Double?
    /// Type of the original file, sent as is when it fits.
    let mediaType: String?
    var state = State.waiting

    init(kind: EvidenceKind, name: String, file: URL, sizeBytes: Int, durationSeconds: Double?, mediaType: String? = nil) {
        self.mediaType = mediaType
        self.kind = kind
        self.name = name
        self.file = file
        self.sizeBytes = sizeBytes
        self.durationSeconds = durationSeconds
    }

    /// Too long a video is refused at once: nothing would make it fit.
    var tooLong: Bool { Self.tooLong(kind, durationSeconds) }
    /// PDFs are sent as they are; photos and videos are made smaller first.
    var tooLarge: Bool { Self.tooLarge(kind, sizeBytes) }

    nonisolated static func tooLong(_ kind: EvidenceKind, _ seconds: Double?) -> Bool {
        kind == .video && (seconds ?? 0) > EvidenceLimits.maxVideoSeconds + EvidenceLimits.videoTolerance
    }

    nonisolated static func tooLarge(_ kind: EvidenceKind, _ bytes: Int) -> Bool {
        kind == .document && bytes > EvidenceLimits.maxDocumentBytes
    }

    var isBusy: Bool { state == .preparing || state == .uploading }
    var failed: Bool { if case .failed = state { true } else { false } }

    deinit { try? FileManager.default.removeItem(at: file) }
}

/// A movie from the photo library, copied to a file we own (the picker's copy disappears).
nonisolated struct PickedMovie: Transferable {
    let url: URL

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { movie in SentTransferredFile(movie.url) } importing: { received in
            let copy = FileManager.default.temporaryDirectory.appending(path: "evidence-\(UUID().uuidString).\(received.file.pathExtension)")
            try FileManager.default.copyItem(at: received.file, to: copy)
            return PickedMovie(url: copy)
        }
    }
}

enum EvidenceFiles {
    /// Reads one item of the photo picker into an attachment.
    static func attachment(from item: PhotosPickerItem) async -> Attachment? {
        if item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }) {
            guard let movie = try? await item.loadTransferable(type: PickedMovie.self) else { return nil }
            let seconds = try? await AVURLAsset(url: movie.url).load(.duration).seconds
            let type = movie.url.pathExtension.lowercased() == "mp4" ? "video/mp4" : "video/quicktime"
            return Attachment(kind: .video, name: movie.url.lastPathComponent, file: movie.url, sizeBytes: size(movie.url),
                              durationSeconds: seconds, mediaType: type)
        }
        // the original bytes (HEIC or JPEG), with their EXIF: date, position, device
        guard let data = try? await item.loadTransferable(type: Data.self) else { return nil }
        let file = FileManager.default.temporaryDirectory.appending(path: "evidence-\(UUID().uuidString).img")
        guard (try? data.write(to: file)) != nil else { return nil }
        return Attachment(kind: .photo, name: "Photo", file: file, sizeBytes: data.count, durationSeconds: nil,
                          mediaType: photoType(data))
    }

    /// A PDF from the Files app: copied while we may read it (security-scoped URL).
    static func attachment(pdf url: URL) -> Attachment? {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let copy = FileManager.default.temporaryDirectory.appending(path: "evidence-\(UUID().uuidString).pdf")
        guard (try? FileManager.default.copyItem(at: url, to: copy)) != nil else { return nil }
        return Attachment(kind: .document, name: url.lastPathComponent, file: copy, sizeBytes: size(copy), durationSeconds: nil)
    }

    /// What is sent: the original whenever it fits, so its metadata (date, GPS position, device) and fingerprint
    /// are the phone's: they are part of the evidence. A photo over 5 MB is re-encoded as JPEG with its metadata
    /// copied; a video over 30 MB is re-exported at 720p with its metadata. PDFs are sent as they are.
    static func prepare(_ a: Attachment) async throws -> (Data, String) {
        switch a.kind {
        case .photo:
            if let type = a.mediaType, a.sizeBytes <= EvidenceLimits.maxPhotoBytes {
                return (try Data(contentsOf: a.file), type)
            }
            return (try photo(a.file), "image/jpeg")
        case .document: return (try Data(contentsOf: a.file), "application/pdf")
        case .video:
            if let type = a.mediaType, a.sizeBytes <= EvidenceLimits.maxVideoBytes {
                return (try Data(contentsOf: a.file), type)
            }
            return (try await video(a.file), "video/mp4")
        }
    }

    /// The type of the original bytes, or nil for one the server doesn't take (then it is re-encoded as JPEG).
    nonisolated static func photoType(_ data: Data) -> String? {
        let b = [UInt8](data.prefix(12))
        guard b.count >= 12 else { return nil }
        if b[0] == 0xFF, b[1] == 0xD8, b[2] == 0xFF { return "image/jpeg" }
        if b[0] == 0x89, b[1] == 0x50, b[2] == 0x4E, b[3] == 0x47 { return "image/png" }
        let ascii = { (from: Int) in String(bytes: b[from..<from + 4], encoding: .isoLatin1) ?? "" }
        if ascii(0) == "RIFF", ascii(8) == "WEBP" { return "image/webp" }
        if ascii(4) == "ftyp", ["heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1"].contains(ascii(8)) {
            return "image/heic"
        }
        return nil
    }

    /// At most 2048 px, upright, JPEG, with the original's metadata (EXIF, GPS, TIFF) carried over.
    private static func photo(_ file: URL) throws -> Data {
        guard let source = CGImageSourceCreateWithURL(file as CFURL, nil) else { throw CocoaError(.fileReadCorruptFile) }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: EvidenceLimits.photoMaxSide,
        ]
        guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else {
            throw CocoaError(.fileReadCorruptFile)
        }
        var properties = (CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any]) ?? [:]
        properties[kCGImagePropertyOrientation] = 1 // the pixels are already upright
        properties[kCGImagePropertyPixelWidth] = nil
        properties[kCGImagePropertyPixelHeight] = nil
        var quality = 0.88
        while true {
            let data = NSMutableData()
            guard let destination = CGImageDestinationCreateWithData(data, UTType.jpeg.identifier as CFString, 1, nil) else {
                throw CocoaError(.fileWriteUnknown)
            }
            properties[kCGImageDestinationLossyCompressionQuality] = quality
            CGImageDestinationAddImage(destination, image, properties as CFDictionary)
            guard CGImageDestinationFinalize(destination) else { throw CocoaError(.fileWriteUnknown) }
            if data.length <= EvidenceLimits.maxPhotoBytes || quality < 0.3 { return data as Data }
            quality -= 0.12
        }
    }

    private static func video(_ file: URL) async throws -> Data {
        for preset in [AVAssetExportPreset1280x720, AVAssetExportPresetMediumQuality] {
            let out = FileManager.default.temporaryDirectory.appending(path: "evidence-\(UUID().uuidString).mp4")
            defer { try? FileManager.default.removeItem(at: out) }
            try await export(file, to: out, preset: preset)
            let data = try Data(contentsOf: out)
            if data.count <= EvidenceLimits.maxVideoBytes { return data }
        }
        throw CocoaError(.fileWriteOutOfSpace)
    }

    private static func export(_ file: URL, to out: URL, preset: String) async throws {
        guard let session = AVAssetExportSession(asset: AVURLAsset(url: file), presetName: preset) else {
            throw CocoaError(.fileReadUnsupportedScheme)
        }
        session.shouldOptimizeForNetworkUse = true
        // keep the date, position and device of the original: they are part of the evidence
        session.metadata = (try? await session.asset.load(.metadata)) ?? []
        if #available(iOS 18, *) {
            try await session.export(to: out, as: .mp4)
        } else {
            session.outputURL = out
            session.outputFileType = .mp4
            nonisolated(unsafe) let running = session
            await withCheckedContinuation { (done: CheckedContinuation<Void, Never>) in
                running.exportAsynchronously { done.resume() }
            }
            if running.status != .completed { throw running.error ?? CocoaError(.fileWriteUnknown) }
        }
    }

    private static func size(_ url: URL) -> Int {
        (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
    }
}

/// Uploads the files of a new report one by one; failures can be retried from the confirmation screen.
@MainActor
enum EvidenceUploader {
    static func upload(_ attachments: [Attachment], report: ReportCreated, api: APIClient) async {
        for a in attachments where a.state == .waiting || a.failed {
            guard let grant = report.evidenceUpload else {
                a.state = .failed(nil)
                continue
            }
            a.state = .preparing
            do {
                let (data, type) = try await EvidenceFiles.prepare(a)
                a.state = .uploading
                try await api.uploadEvidence(reportId: report.id, grant: grant, data: data, mediaType: type)
                a.state = .sent
            } catch let error as APIError {
                a.state = .failed(error.problem?.detail)
            } catch {
                a.state = .failed(nil)
            }
        }
    }
}

// MARK: - Views

/// Last step: up to three photos, videos or PDFs, never public.
struct EvidencePickerSection: View {
    @Environment(Localizer.self) private var l
    let draft: ReportDraft
    @State private var picked: [PhotosPickerItem] = []
    @State private var importingPdf = false

    var body: some View {
        Card {
            Text(l.t("evidence.title")).font(.headline).foregroundStyle(Theme.ink)
            Text(l.t("evidence.hint")).font(.footnote).foregroundStyle(Theme.secondary)
            ForEach(draft.attachments) { a in
                AttachmentRow(attachment: a) { draft.attachments.removeAll { $0.id == a.id } }
            }
            if draft.attachments.count < EvidenceLimits.maxFiles {
                HStack {
                    // the shared library and the current encoding hand over the original file, metadata included
                    PhotosPicker(selection: $picked, maxSelectionCount: EvidenceLimits.maxFiles - draft.attachments.count,
                                 matching: .any(of: [.images, .videos]), preferredItemEncoding: .current,
                                 photoLibrary: .shared()) {
                        Label(l.t("evidence.addMedia"), systemImage: "photo.on.rectangle")
                    }
                    .buttonStyle(.secondary)
                    .accessibilityIdentifier("evidence.addMedia")
                    Button { importingPdf = true } label: { Label(l.t("evidence.addPdf"), systemImage: "doc") }
                        .buttonStyle(.secondary)
                }
            }
        }
        .onChange(of: picked) { _, items in
            guard !items.isEmpty else { return }
            picked = []
            Task {
                for item in items {
                    if draft.attachments.count < EvidenceLimits.maxFiles, let a = await EvidenceFiles.attachment(from: item) {
                        draft.attachments.append(a)
                    }
                }
            }
        }
        .fileImporter(isPresented: $importingPdf, allowedContentTypes: [.pdf]) { result in
            if case .success(let url) = result, let a = EvidenceFiles.attachment(pdf: url), draft.attachments.count < EvidenceLimits.maxFiles {
                draft.attachments.append(a)
            }
        }
    }
}

struct AttachmentRow: View {
    @Environment(Localizer.self) private var l
    let attachment: Attachment
    var onRemove: (() -> Void)?

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: icon).foregroundStyle(Theme.secondary)
            VStack(alignment: .leading, spacing: 2) {
                Text(attachment.name).lineLimit(1).foregroundStyle(Theme.ink)
                if let problem {
                    Text(problem).font(.footnote).foregroundStyle(Theme.error)
                }
            }
            Spacer()
            switch attachment.state {
            case .preparing, .uploading: ProgressView()
            case .sent: Image(systemName: "checkmark.circle.fill").foregroundStyle(Theme.success)
                    .accessibilityLabel(l.t("evidence.sent"))
            case .failed: Image(systemName: "exclamationmark.circle").foregroundStyle(Theme.error)
            case .waiting:
                if let onRemove {
                    Button(action: onRemove) { Image(systemName: "xmark.circle.fill").foregroundStyle(Theme.secondary) }
                        .accessibilityLabel(l.t("evidence.remove", attachment.name))
                }
            }
        }
    }

    private var icon: String {
        switch attachment.kind {
        case .photo: "photo"
        case .video: "film"
        case .document: "doc.text"
        }
    }

    private var problem: String? {
        if attachment.tooLong { return l.t("evidence.tooLong", Int(EvidenceLimits.maxVideoSeconds)) }
        if attachment.tooLarge { return l.t("evidence.tooLarge", EvidenceLimits.maxDocumentBytes / (1024 * 1024)) }
        if case .failed(let detail) = attachment.state { return detail ?? l.t("evidence.failed") }
        return nil
    }
}

/// Confirmation screen: what happened to each file, and a retry.
struct EvidenceProgressSection: View {
    @Environment(Localizer.self) private var l
    @Environment(AppModel.self) private var app
    let attachments: [Attachment]
    let report: ReportCreated

    var body: some View {
        if !attachments.isEmpty {
            Card {
                Text(l.t("evidence.title")).font(.headline).foregroundStyle(Theme.ink)
                Text(l.t(busy ? "evidence.uploading" : failed ? "evidence.someFailed" : "evidence.allSent"))
                    .font(.footnote).foregroundStyle(Theme.secondary)
                ForEach(attachments) { AttachmentRow(attachment: $0) }
                if failed && !busy && report.evidenceUpload != nil {
                    Button(l.t("evidence.retry")) { Task { await EvidenceUploader.upload(attachments, report: report, api: app.api) } }
                        .buttonStyle(.secondary)
                }
            }
            .task { await EvidenceUploader.upload(attachments, report: report, api: app.api) }
        }
    }

    private var busy: Bool { attachments.contains { $0.isBusy } }
    private var failed: Bool { attachments.contains { $0.failed } }
}
