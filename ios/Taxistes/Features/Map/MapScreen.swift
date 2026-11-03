import SwiftUI

/// Home: the map of published reports, a search bar, recent incidents and the report button (mockup 03).
struct MapScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    @Environment(GazetteerStore.self) private var gazetteer
    @State private var model: MapModel?
    @State private var selectedReport: SelectedReport?
    @State private var selectedZone: String?
    @State private var showFilters = false
    @State private var showRecent = false
    @State private var statsArea: StatsArea?

    struct StatsArea: Identifiable { let id: String }

    struct SelectedReport: Identifiable { let id: UUID }

    var body: some View {
        ZStack {
            if let model {
                ReportsMapView(
                    styleURL: AppConfig.current.mapStyleURL(for: l.language),
                    content: model.content(reference: reference, gazetteer: gazetteer.gazetteer),
                    initialCamera: app.mapCamera,
                    onRegionChange: { box, zoom in model.regionChanged(box, zoom: zoom) },
                    onCameraChange: { app.mapCamera = $0 },
                    onSelectReport: { selectedReport = SelectedReport(id: $0) },
                    onSelectZone: { selectedZone = $0 })
                // the base map's labels follow the language: a new map view, reopened on the same camera
                .id(l.language)
                    .ignoresSafeArea(edges: .top)
                overlays(model)
            }
        }
        .background(Theme.background)
        .onAppear {
            if model == nil { model = MapModel(api: app.api) }
        }
        .onChange(of: l.language) { model?.reload() }
        .sheet(item: $selectedReport) { selection in
            NavigationStack { ReportCardView(id: selection.id) }
                .presentationDetents([.medium, .large])
        }
        .sheet(item: $statsArea) { area in
            NavigationStack { StatsView(areaCode: area.id) }
        }
        .sheet(isPresented: $showFilters) {
            if let model { MapFilterSheet(model: model).presentationDetents([.medium, .large]) }
        }
    }

    @ViewBuilder
    private func overlays(_ model: MapModel) -> some View {
        VStack(spacing: 10) {
            HStack(spacing: 10) {
                Button {
                    app.tab = .search
                    app.searchFocusRequest += 1
                } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "magnifyingglass")
                        Text(l.t("map.searchPlaceholder")).frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .foregroundStyle(Theme.secondary)
                    .padding(.horizontal, 16)
                    .frame(minHeight: 50)
                    .background(Theme.surface, in: .capsule)
                    .shadow(color: .black.opacity(0.08), radius: 8, y: 2)
                }
                .buttonStyle(.plain)
                Button { showFilters = true } label: {
                    Image(systemName: "slider.horizontal.3")
                        .font(.headline)
                        .foregroundStyle(Theme.ink)
                        .frame(width: 50, height: 50)
                        .background(Theme.surface, in: .circle)
                        .shadow(color: .black.opacity(0.08), radius: 8, y: 2)
                        .overlay(alignment: .topTrailing) {
                            if !model.types.isEmpty || model.period != .month || model.mode != .points {
                                Circle().fill(Theme.primary).frame(width: 12, height: 12)
                            }
                        }
                }
                .accessibilityLabel(l.t("map.filters"))
                .accessibilityIdentifier("map.filters")
            }
            if model.isLoading {
                ProgressView().padding(8).background(Theme.surface, in: .capsule)
            } else if let error = model.error {
                ErrorBanner(message: l.message(for: error)) { model.reload() }.background(Theme.surface, in: .rect(cornerRadius: Theme.controlRadius))
            } else if model.isTruncated {
                notice(l.t("map.countTruncated", MapModel.pointLimit))
            }
            if let code = selectedZone, let zone = zoneSummary(code, model) {
                HStack(spacing: 8) {
                    notice(zone).onTapGesture { selectedZone = nil }
                    Button(l.t("map.zoneStats")) { statsArea = StatsArea(id: code) }
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(Theme.ink)
                        .padding(.horizontal, 14).frame(minHeight: 44)
                        .background(Theme.surface, in: .capsule)
                        .accessibilityIdentifier("map.zoneStats")
                }
            }
            Spacer()
            bottomPanel(model)
        }
        .padding(.horizontal, 16)
        .padding(.top, 8)
        .padding(.bottom, 12)
    }

    private func notice(_ text: String) -> some View {
        Text(text)
            .font(.footnote.weight(.medium))
            .foregroundStyle(Theme.ink)
            .padding(.horizontal, 14).padding(.vertical, 8)
            .background(Theme.surface, in: .capsule)
            .shadow(color: .black.opacity(0.06), radius: 6, y: 2)
    }

    private func zoneSummary(_ code: String, _ model: MapModel) -> String? {
        guard let stat = model.areaStats?.areas.first(where: { $0.code == code }) else { return nil }
        return "\(stat.name) · \(l.t("map.zoneCount", stat.count))"
    }

    @ViewBuilder
    private func bottomPanel(_ model: MapModel) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(.snappy) { showRecent.toggle() }
            } label: {
                HStack {
                    Text(l.t("map.recent")).font(.headline)
                    Text("\(model.features.count)").font(.subheadline).foregroundStyle(Theme.secondary)
                    Spacer()
                    Image(systemName: showRecent ? "chevron.down" : "chevron.up").foregroundStyle(Theme.secondary)
                }
                .foregroundStyle(Theme.ink)
                .padding(.horizontal, 16)
                .frame(minHeight: 48)
                .contentShape(.rect)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("map.recent")
            if showRecent {
                Divider()
                if model.hasLoaded && model.features.isEmpty {
                    StateView(systemImage: "checkmark.seal", title: l.t("map.empty.title"), message: l.t("map.empty.body"))
                } else {
                    ScrollView {
                        LazyVStack(spacing: 0) {
                            ForEach(model.recent.prefix(30), id: \.properties.id) { feature in
                                Button { selectedReport = SelectedReport(id: feature.properties.id) } label: {
                                    RecentRow(feature: feature)
                                }
                                .buttonStyle(.plain)
                                Divider().padding(.leading, 52)
                            }
                        }
                    }
                    .frame(maxHeight: 260)
                }
            }
            Button {
                app.startReport()
            } label: {
                Label(l.t("map.reportCta"), systemImage: "plus")
            }
            .buttonStyle(.primary)
            .padding(12)
            .accessibilityIdentifier("map.report")
        }
        .background(Theme.surface, in: .rect(cornerRadius: 16))
        .shadow(color: .black.opacity(0.1), radius: 12, y: 4)
    }
}

private struct RecentRow: View {
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    @Environment(GazetteerStore.self) private var gazetteer
    let feature: ReportFeatureCollection.Feature

    var body: some View {
        let type = reference.type(feature.properties.incidentType)
        HStack(spacing: 12) {
            SeverityBadge(level: type?.severity ?? 3)
            VStack(alignment: .leading, spacing: 2) {
                Text(type?.label ?? feature.properties.incidentType).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.ink)
                Text(subtitle).font(.caption).foregroundStyle(Theme.secondary)
            }
            Spacer()
            Image(systemName: "chevron.forward").font(.caption).foregroundStyle(Theme.secondary)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .contentShape(.rect)
    }

    private var subtitle: String {
        var parts: [String] = []
        if let code = feature.properties.governorate {
            parts.append(gazetteer.gazetteer?[code]?.name(l.language) ?? code)
        }
        if let date = feature.properties.occurredAt {
            parts.append(l.relative(date))
        }
        return parts.joined(separator: " · ")
    }
}

/// Display mode, period and incident types (mockup 03 filters, same options as the web).
struct MapFilterSheet: View {
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    @Environment(\.dismiss) private var dismiss
    @Bindable var model: MapModel

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle(l.t("map.pois"), isOn: Binding(get: { model.showPois },
                                                         set: { model.setPois($0, language: l.language) }))
                        .accessibilityIdentifier("map.pois")
                    if model.showPois {
                        // the legend lives here, not over the map, where it would squeeze the panels
                        ForEach(PoiBundle.kinds, id: \.kind) { kind in
                            Label {
                                Text(l.t("poi.\(kind.kind)")).foregroundStyle(Theme.ink)
                            } icon: {
                                Circle().fill(Color(hex: kind.color)).frame(width: 12, height: 12)
                            }
                        }
                    }
                } footer: {
                    Text(l.t("map.poisHint")).foregroundStyle(Theme.secondary)
                }
                Section(l.t("map.mode")) {
                    Picker(l.t("map.mode"), selection: $model.mode) {
                        ForEach(MapMode.allCases, id: \.self) { Text(l.t("map.modes.\($0.rawValue)")).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .listRowBackground(Color.clear)
                    if model.mode == .zones {
                        Text(l.t("map.zonesHint")).font(.footnote).foregroundStyle(Theme.secondary)
                    }
                }
                Section(l.t("map.period")) {
                    Picker(l.t("map.period"), selection: $model.period) {
                        ForEach(MapPeriod.allCases, id: \.self) { Text(l.t("map.periods.\($0.rawValue)")).tag($0) }
                    }
                    .pickerStyle(.inline)
                    .labelsHidden()
                }
                Section(l.t("map.types")) {
                    Button {
                        model.types = []
                    } label: {
                        row(l.t("map.allTypes"), selected: model.types.isEmpty)
                    }
                    // praise is not on the incident map
                    ForEach(reference.negativeTypes) { type in
                        Button {
                            if model.types.contains(type.code) { model.types.remove(type.code) } else { model.types.insert(type.code) }
                        } label: {
                            HStack(spacing: 10) {
                                SeverityBadge(level: type.severity)
                                row(type.label, selected: model.types.contains(type.code))
                            }
                        }
                    }
                }
            }
            .navigationTitle(l.t("map.filters"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(l.t("common.done")) { dismiss() } }
            }
        }
    }

    private func row(_ label: String, selected: Bool) -> some View {
        HStack {
            Text(label).foregroundStyle(Theme.ink)
            Spacer()
            if selected { Image(systemName: "checkmark").foregroundStyle(Theme.ink) }
        }
    }
}
