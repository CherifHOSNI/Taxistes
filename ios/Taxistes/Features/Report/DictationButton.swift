import AVFoundation
import Speech
import SwiftUI

/// Dictation with on-device recognition only (`requiresOnDeviceRecognition`): the audio never leaves the phone.
/// Where the language has no on-device model, there is no button, never a fallback to Apple's servers.
@MainActor
@Observable
final class Dictation {
    enum State: Equatable {
        case idle, listening, nothingHeard, noPermission, failed
    }

    private(set) var state: State = .idle
    private(set) var partial = ""

    @ObservationIgnored private let recognizer: SFSpeechRecognizer?
    @ObservationIgnored private let engine = AVAudioEngine()
    @ObservationIgnored private var request: SFSpeechAudioBufferRecognitionRequest?
    @ObservationIgnored private var task: SFSpeechRecognitionTask?

    init(language: AppLanguage) {
        recognizer = Self.locales(language).lazy.compactMap { SFSpeechRecognizer(locale: $0) }
            .first { $0.supportsOnDeviceRecognition }
    }

    /// Tunisian has no recognizer of its own: Arabic of another region is the closest the phone may have.
    nonisolated static func locales(_ language: AppLanguage) -> [Locale] {
        switch language {
        case .fr: [Locale(identifier: "fr-FR")]
        case .en: [Locale(identifier: "en-US")]
        case .ar: ["ar-TN", "ar-SA", "ar-AE"].map(Locale.init(identifier:))
        }
    }

    var isAvailable: Bool { recognizer != nil }

    func toggle(onText: @escaping (String) -> Void) {
        if state == .listening { stop() } else { Task { await start(onText: onText) } }
    }

    private func start(onText: @escaping (String) -> Void) async {
        guard let recognizer else { return }
        let speech = await withCheckedContinuation { c in SFSpeechRecognizer.requestAuthorization { c.resume(returning: $0) } }
        let microphone = await AVAudioApplication.requestRecordPermission()
        guard speech == .authorized, microphone else { state = .noPermission; return }

        let request = SFSpeechAudioBufferRecognitionRequest()
        request.requiresOnDeviceRecognition = true
        request.shouldReportPartialResults = true
        do {
            try AVAudioSession.sharedInstance().setCategory(.record, mode: .measurement, options: .duckOthers)
            try AVAudioSession.sharedInstance().setActive(true, options: .notifyOthersOnDeactivation)
            let input = engine.inputNode
            input.installTap(onBus: 0, bufferSize: 1024, format: input.outputFormat(forBus: 0)) { buffer, _ in
                request.append(buffer)
            }
            engine.prepare()
            try engine.start()
        } catch {
            state = .failed
            return
        }
        self.request = request
        state = .listening
        partial = ""
        task = recognizer.recognitionTask(with: request) { [weak self] result, error in
            let text = result?.bestTranscription.formattedString
            let isFinal = result?.isFinal ?? false
            Task { @MainActor in
                guard let self else { return }
                if let text { self.partial = text }
                if isFinal || error != nil {
                    let heard = self.partial.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !heard.isEmpty { onText(heard) }
                    self.finish(heard.isEmpty ? .nothingHeard : .idle)
                }
            }
        }
    }

    /// Ends the audio; the recognizer then delivers its final result.
    func stop() {
        engine.stop()
        engine.inputNode.removeTap(onBus: 0)
        request?.endAudio()
    }

    private func finish(_ next: State) {
        if engine.isRunning { stop() }
        task = nil
        request = nil
        partial = ""
        state = next
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}

/// "Dictate" under the description; appends what was said.
struct DictationButton: View {
    @Environment(Localizer.self) private var l
    @State private var dictation: Dictation?
    let onText: (String) -> Void

    var body: some View {
        Group {
            if let dictation, dictation.isAvailable {
                VStack(alignment: .leading, spacing: 4) {
                    Button { dictation.toggle(onText: onText) } label: {
                        Label(l.t(dictation.state == .listening ? "dictation.stop" : "dictation.start"),
                              systemImage: dictation.state == .listening ? "stop.fill" : "mic.fill")
                    }
                    .buttonStyle(.secondary)
                    .accessibilityIdentifier("report.dictate")
                    Text(status(dictation)).font(.footnote).foregroundStyle(Theme.secondary)
                        .accessibilityAddTraits(.updatesFrequently)
                }
            }
        }
        .task(id: l.language) { dictation = Dictation(language: l.language) }
        .onDisappear { dictation?.stop() }
    }

    private func status(_ dictation: Dictation) -> String {
        switch dictation.state {
        case .idle: l.t("dictation.hint")
        case .listening: dictation.partial.isEmpty ? l.t("dictation.listening") : dictation.partial
        case .nothingHeard: l.t("dictation.nothing")
        case .noPermission: l.t("dictation.permission")
        case .failed: l.t("dictation.failed")
        }
    }
}
