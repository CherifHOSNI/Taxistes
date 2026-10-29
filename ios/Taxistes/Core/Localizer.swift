import Foundation
import Observation
import SwiftUI

/// The three app languages. Tunisian Arabic uses the `ar` localization and is sent to the API as `ar-TN`.
nonisolated enum AppLanguage: String, CaseIterable, Sendable, Identifiable {
    case fr, en, ar

    var id: String { rawValue }

    /// `Accept-Language` / `locale` value understood by the backend (`SupportedLocales`).
    var apiCode: String {
        switch self {
        case .fr: "fr"
        case .en: "en"
        case .ar: "ar-TN"
        }
    }

    /// Formatting locale: dates, numbers. Tunisian conventions: 24-hour clock, Western digits.
    var locale: Locale {
        switch self {
        case .fr: Locale(identifier: "fr_TN@hours=h23")
        case .en: Locale(identifier: "en_TN@hours=h23")
        case .ar: Locale(identifier: "ar_TN@numbers=latn;hours=h23")
        }
    }

    /// Separator between place names ("El Menzah 6, Ariana").
    var listSeparator: String { self == .ar ? "، " : ", " }

    var layoutDirection: LayoutDirection { self == .ar ? .rightToLeft : .leftToRight }

    /// Name of the language in that language, for the picker.
    var nativeName: String {
        switch self {
        case .fr: "Français"
        case .en: "English"
        case .ar: "الدارجة التونسية"
        }
    }

    static func from(apiCode: String?) -> AppLanguage? {
        switch apiCode {
        case "fr": .fr
        case "en": .en
        case "ar-TN", "ar": .ar
        default: nil
        }
    }

    /// First system language the app supports, French otherwise (the most common in Tunisia).
    static var systemDefault: AppLanguage {
        for identifier in Locale.preferredLanguages {
            if let language = AppLanguage(rawValue: String(identifier.prefix(2))) { return language }
        }
        return .fr
    }
}

/// In-app language switching. Strings come from `Localizable.xcstrings`, looked up in the chosen
/// `.lproj` so the language can change without restarting, independently of the system language.
@Observable
final class Localizer {
    var language: AppLanguage {
        didSet {
            defaults.set(language.rawValue, forKey: Self.languageKey)
            bundle = Self.bundle(for: language)
        }
    }

    @ObservationIgnored private var bundle: Bundle
    @ObservationIgnored private let defaults: UserDefaults
    private static let languageKey = "taxistes.language"

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        let saved = defaults.string(forKey: Self.languageKey).flatMap(AppLanguage.init(rawValue:))
        language = saved ?? .systemDefault
        bundle = Self.bundle(for: saved ?? .systemDefault)
    }

    /// Whether the user picked a language yet (first launch shows the picker).
    var hasChosenLanguage: Bool {
        defaults.string(forKey: Self.languageKey) != nil
    }

    func t(_ key: String) -> String {
        _ = language // observation: views re-render on a language change
        return bundle.localizedString(forKey: key, value: nil, table: nil)
    }

    func t(_ key: String, _ args: CVarArg...) -> String {
        String(format: t(key), locale: language.locale, arguments: args)
    }

    var locale: Locale { language.locale }

    private static func bundle(for language: AppLanguage) -> Bundle {
        Bundle.main.path(forResource: language.rawValue, ofType: "lproj").flatMap(Bundle.init(path:)) ?? .main
    }

    // MARK: Formatting

    func dateTime(_ date: Date) -> String {
        date.formatted(Date.FormatStyle(date: .abbreviated, time: .shortened).locale(locale))
    }

    func day(_ date: Date) -> String {
        date.formatted(Date.FormatStyle(date: .long, time: .omitted).locale(locale))
    }

    func monthYear(_ date: Date) -> String {
        date.formatted(Date.FormatStyle().month(.wide).year().locale(locale))
    }

    func relative(_ date: Date, now: Date = .now) -> String {
        let formatter = RelativeDateTimeFormatter()
        formatter.locale = locale
        formatter.unitsStyle = .full
        return formatter.localizedString(for: date, relativeTo: now)
    }
}
