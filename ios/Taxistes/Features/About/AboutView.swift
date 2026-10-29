import SwiftUI

/// Privacy commitments, sources and licences (ODbL attribution is required for the gazetteer and the map).
struct AboutView: View {
    @Environment(Localizer.self) private var l

    private let sections: [(key: String, icon: String)] = [
        ("anonymous", "person.fill.questionmark"),
        ("location", "mappin.and.ellipse"),
        ("attestation", "checkmark.shield"),
        ("noTrackers", "eye.slash"),
        ("vehicle", "car"),
        ("moderation", "person.2.badge.gearshape"),
        ("rights", "hand.raised"),
        ("credits", "doc.text"),
    ]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text(l.t("about.lead")).font(.body).foregroundStyle(Theme.secondary)
                ForEach(sections, id: \.key) { section in
                    Card {
                        Label(l.t("about.\(section.key).title"), systemImage: section.icon).font(.headline).foregroundStyle(Theme.ink)
                        Text(l.t("about.\(section.key).body")).font(.subheadline).foregroundStyle(Theme.secondary)
                    }
                }
                Text("Taxistes \(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "")")
                    .font(.caption).foregroundStyle(Theme.secondary).frame(maxWidth: .infinity)
            }
            .padding(Theme.gutter)
        }
        .background(Theme.background)
        .navigationTitle(l.t("about.title"))
    }
}
