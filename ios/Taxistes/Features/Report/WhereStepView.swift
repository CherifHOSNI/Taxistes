import SwiftUI

/// Step 3 (mockup 06): when, where (exact · approximate · area · unknown) and optional details.
struct WhereStepView: View {
    @Environment(Localizer.self) private var l
    @Environment(GazetteerStore.self) private var gazetteer
    @Bindable var draft: ReportDraft

    @State private var locating = false
    @State private var locationError: String?
    @State private var showAreaPicker = false
    @State private var locationService = LocationService()

    var body: some View {
        Text(l.t("report.where.title")).font(.title.bold()).foregroundStyle(Theme.ink)

        VStack(alignment: .leading, spacing: 8) {
            FieldLabel(text: l.t("report.when"))
            DatePicker(l.t("report.when"), selection: $draft.occurredAt, in: ...Date(), displayedComponents: [.date, .hourAndMinute])
                .labelsHidden()
                .frame(maxWidth: .infinity, alignment: .leading)
            Text(l.t("report.whenHint")).font(.footnote).foregroundStyle(Theme.secondary)
        }

        VStack(alignment: .leading, spacing: 10) {
            FieldLabel(text: l.t("report.where.place"), optional: l.t("common.optional"))
            ChoiceBar(options: [(LocationChoice.approximate, l.t("report.where.mode.approximate")),
                                (.exact, l.t("report.where.mode.exact")),
                                (.area, l.t("report.where.mode.area"))],
                      selection: Binding(get: { draft.location == .none ? .approximate : draft.location },
                                         set: { draft.location = $0 }))
                // grey rather than faded: half-transparent text would fall below 4.5:1
                .saturation(draft.location == .none ? 0 : 1)
                .accessibilityIdentifier("report.locationMode")
            if draft.location != .none {
                Text(l.t("report.where.hint.\(draft.location)")).font(.footnote).foregroundStyle(Theme.secondary)
            }
            switch draft.location {
            case .approximate, .exact: pointPicker
            case .area: areaPicker
            case .none: EmptyView()
            }
            if let locationError {
                Text(locationError).font(.footnote).foregroundStyle(Theme.error)
            }
            Toggle(l.t("report.where.unknownPlace"), isOn: Binding(
                get: { draft.location == .none },
                set: { draft.location = $0 ? .none : .approximate }))
                .font(.subheadline)
                .tint(Theme.primary)
                .accessibilityIdentifier("report.unknownPlace")
        }

        VStack(alignment: .leading, spacing: 8) {
            FieldLabel(text: l.t("report.details.label"), optional: draft.detailsRequired ? nil : l.t("common.optional"))
            TextField(l.t("report.details.placeholder"), text: $draft.details, axis: .vertical)
                .lineLimit(4...8)
                .padding(12)
                .background(Theme.surface, in: .rect(cornerRadius: Theme.controlRadius))
                .overlay(RoundedRectangle(cornerRadius: Theme.controlRadius)
                    .stroke(draft.detailsAreValid ? Theme.border : Theme.error))
                .accessibilityIdentifier("report.details")
            HStack {
                Label(l.t("report.details.hint"), systemImage: "lock").font(.footnote).foregroundStyle(Theme.secondary)
                Spacer()
                Text(verbatim: "\(draft.details.count)/\(ReportDraft.detailsLimit)").font(.caption.monospacedDigit())
                    .foregroundStyle(draft.details.count > ReportDraft.detailsLimit ? Theme.error : Theme.secondary)
            }
            DictationButton { said in
                let text = [draft.details.trimmingCharacters(in: .whitespacesAndNewlines), said].filter { !$0.isEmpty }
                    .joined(separator: " ")
                draft.details = String(text.prefix(ReportDraft.detailsLimit))
            }
        }
    }

    // MARK: Exact / approximate

    private var pointPicker: some View {
        VStack(alignment: .leading, spacing: 8) {
            PinPickerMap(pin: $draft.pin, showsCell: draft.location == .approximate)
                .frame(height: 240)
                .clipShape(.rect(cornerRadius: Theme.cardRadius))
                .overlay(RoundedRectangle(cornerRadius: Theme.cardRadius).stroke(Theme.border))
            HStack {
                Button {
                    Task { await useMyPosition { draft.pin = $0 } }
                } label: {
                    Label(l.t("report.where.useMyPosition"), systemImage: "location.fill")
                        .frame(minHeight: 44)
                        .contentShape(.rect)
                }
                .disabled(locating)
                Spacer()
                if draft.pin != nil {
                    Button(l.t("report.where.removePin"), role: .destructive) { draft.pin = nil }
                }
            }
            .font(.subheadline.weight(.semibold))
            Text(pinCaption).font(.footnote).foregroundStyle(draft.pin == nil ? Theme.secondary : Theme.ink)
        }
    }

    private var pinCaption: String {
        guard let pin = draft.pin else { return l.t("report.where.tapHint") }
        guard let placement = gazetteer.gazetteer?.locate(pin) else { return l.t("report.where.outside") }
        return PlaceName.of(placement, l.language)
    }

    // MARK: Area

    @ViewBuilder
    private var areaPicker: some View {
        if let gz = gazetteer.gazetteer {
            VStack(alignment: .leading, spacing: 10) {
                Button {
                    showAreaPicker = true
                } label: {
                    HStack {
                        Image(systemName: "mappin.and.ellipse")
                        if let entry = gz[draft.areaCode] {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(entry.name(l.language)).font(.body.weight(.semibold))
                                Text(PlaceName.of(gz.placement(of: entry), l.language)).font(.caption).foregroundStyle(Theme.secondary)
                            }
                        } else {
                            Text(l.t("report.where.chooseArea"))
                        }
                        Spacer()
                        Image(systemName: "chevron.forward").font(.caption)
                    }
                    .foregroundStyle(Theme.ink)
                    .fieldStyle(invalid: false)
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("report.chooseArea")
                Button {
                    // Resolved on the phone: AREA mode never sends the coordinates.
                    Task {
                        await useMyPosition { point in
                            if let placement = gz.locate(point) { draft.areaCode = placement.area.code }
                            else { locationError = l.t("report.where.outside") }
                        }
                    }
                } label: {
                    Label(l.t("report.where.areaFromPosition"), systemImage: "location.fill")
                        .frame(minHeight: 44)
                        .contentShape(.rect)
                }
                .font(.subheadline.weight(.semibold))
                .disabled(locating)
            }
            .sheet(isPresented: $showAreaPicker) {
                AreaPickerView(gazetteer: gz) { draft.areaCode = $0.code }
            }
        } else {
            HStack(spacing: 10) {
                ProgressView()
                Text(l.t("report.where.gazetteerLoading")).font(.footnote).foregroundStyle(Theme.secondary)
            }
            .task { await gazetteer.refresh() }
        }
    }

    private func useMyPosition(_ apply: (LatLon) -> Void) async {
        locating = true
        locationError = nil
        defer { locating = false }
        do {
            apply(try await locationService.currentPosition())
        } catch LocationService.Failure.denied {
            locationError = l.t("report.where.geoDenied")
        } catch is CancellationError {
        } catch {
            locationError = l.t("report.where.geoUnavailable")
        }
    }
}
