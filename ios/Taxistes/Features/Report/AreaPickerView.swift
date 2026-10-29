import SwiftUI

/// AREA mode picker (plan §9.5): search in the three languages, or drill down
/// governorate → délégation / municipalité → quartier. Works offline from the cached gazetteer,
/// and the search text never leaves the phone.
struct AreaPickerView: View {
    @Environment(Localizer.self) private var l
    @Environment(\.dismiss) private var dismiss
    let gazetteer: Gazetteer
    let onPick: (Gazetteer.Entry) -> Void

    @State private var query = ""

    var body: some View {
        NavigationStack {
            List {
                if query.count >= 2 {
                    let results = gazetteer.search(query, language: l.language)
                    if results.isEmpty {
                        Text(l.t("areaPicker.noResult")).foregroundStyle(Theme.secondary)
                    }
                    ForEach(results) { entry in
                        Button { pick(entry) } label: { AreaRow(entry: entry, gazetteer: gazetteer, showsContext: true) }
                    }
                } else {
                    Section(l.t("areaPicker.governorates")) {
                        ForEach(sorted(gazetteer.governorates)) { entry in
                            NavigationLink(value: entry) { AreaRow(entry: entry, gazetteer: gazetteer, showsContext: false) }
                        }
                    }
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: l.t("areaPicker.search"))
            .navigationTitle(l.t("areaPicker.title"))
            .navigationBarTitleDisplayMode(.inline)
            .navigationDestination(for: Gazetteer.Entry.self) { entry in
                AreaChildrenView(entry: entry, gazetteer: gazetteer, onPick: pick)
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(l.t("common.cancel")) { dismiss() } }
            }
        }
        .environment(\.locale, l.locale)
        .environment(\.layoutDirection, l.language.layoutDirection)
    }

    private func sorted(_ entries: [Gazetteer.Entry]) -> [Gazetteer.Entry] {
        entries.sorted { $0.name(l.language).localizedCompare($1.name(l.language)) == .orderedAscending }
    }

    private func pick(_ entry: Gazetteer.Entry) {
        onPick(entry)
        dismiss()
    }
}

/// One level of the drill-down: choose this area, or go finer.
private struct AreaChildrenView: View {
    @Environment(Localizer.self) private var l
    let entry: Gazetteer.Entry
    let gazetteer: Gazetteer
    let onPick: (Gazetteer.Entry) -> Void

    var body: some View {
        let children = gazetteer.children(of: entry.code)
        List {
            Section {
                Button { onPick(entry) } label: {
                    Label(l.t("areaPicker.chooseThis", entry.name(l.language)), systemImage: "checkmark.circle")
                        .font(.body.weight(.semibold))
                }
                .accessibilityIdentifier("areaPicker.chooseThis")
            }
            ForEach([AreaLevel.delegation, .municipality, .neighbourhood], id: \.self) { level in
                let items = children.filter { $0.level == level }
                    .sorted { $0.name(l.language).localizedCompare($1.name(l.language)) == .orderedAscending }
                if !items.isEmpty {
                    Section(l.t("areaPicker.level.\(level.rawValue)")) {
                        ForEach(items) { child in
                            if gazetteer.children(of: child.code).isEmpty {
                                Button { onPick(child) } label: { AreaRow(entry: child, gazetteer: gazetteer, showsContext: false) }
                            } else {
                                NavigationLink(value: child) { AreaRow(entry: child, gazetteer: gazetteer, showsContext: false) }
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle(entry.name(l.language))
    }
}

private struct AreaRow: View {
    @Environment(Localizer.self) private var l
    let entry: Gazetteer.Entry
    let gazetteer: Gazetteer
    let showsContext: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(entry.name(l.language)).foregroundStyle(Theme.ink)
            if showsContext {
                Text(context).font(.caption).foregroundStyle(Theme.secondary)
            }
        }
    }

    private var context: String {
        let level = l.t("areaPicker.levelName.\(entry.level.rawValue)")
        let parents = [gazetteer[entry.parent], gazetteer[entry.governorate]]
            .compactMap { $0 }.filter { $0 != entry }
            .reduce(into: [Gazetteer.Entry]()) { if !$0.contains($1) { $0.append($1) } }
            .map { $0.name(l.language) }
        return ([level] + parents).joined(separator: " · ")
    }
}
