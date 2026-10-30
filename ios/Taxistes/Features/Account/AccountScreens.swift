import SwiftUI

/// Bring an existing account to this phone with the recovery code or the recovery e-mail.
struct RecoverAccountView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(Session.self) private var session
    @Environment(\.dismiss) private var dismiss

    enum Method: Hashable { case code, email }
    @State private var method: Method = .code
    @State private var code = ""
    @State private var email = ""
    @State private var emailCode = ""
    @State private var emailSent = false
    @State private var busy = false
    @State private var error: Error?
    @State private var newCode: RecoveryCodeSheet.Code?

    var body: some View {
        Form {
            Section {
                Text(l.t("account.recover.hint")).font(.subheadline).foregroundStyle(Theme.secondary)
                Picker(l.t("account.recover.with"), selection: $method) {
                    Text(l.t("account.recover.byCode")).tag(Method.code)
                    Text(l.t("account.recover.byEmail")).tag(Method.email)
                }
                .pickerStyle(.segmented)
            }
            switch method {
            case .code:
                Section(l.t("account.recover.code")) {
                    TextField("XXXXX-XXXXX-XXXXX-XXXXX", text: $code)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .font(.system(.body, design: .monospaced))
                        .environment(\.layoutDirection, .leftToRight)
                }
            case .email:
                Section(l.t("account.recover.email")) {
                    TextField("nom@exemple.tn", text: $email)
                        .keyboardType(.emailAddress)
                        .textContentType(.emailAddress)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button(l.t("account.recover.sendCode")) {
                        run {
                            try await app.api.requestRecoveryEmail(email.trimmingCharacters(in: .whitespaces))
                            emailSent = true
                        }
                    }
                    .disabled(!email.contains("@"))
                    if emailSent {
                        Text(l.t("account.recover.emailSent")).font(.footnote).foregroundStyle(Theme.secondary)
                        TextField(l.t("account.recover.emailCode"), text: $emailCode)
                            .keyboardType(.asciiCapable)
                            .textContentType(.oneTimeCode)
                    }
                }
            }
            if let error {
                Section { Text(l.message(for: error)).foregroundStyle(Theme.error) }
            }
            Section {
                Button(l.t("account.recover.submit")) {
                    run {
                        let issued: String? = switch method {
                        case .code: try await session.recover(code: code.trimmingCharacters(in: .whitespaces))
                        case .email: try await session.recover(email: email.trimmingCharacters(in: .whitespaces),
                                                                emailCode: emailCode.trimmingCharacters(in: .whitespaces))
                        }
                        if let issued { newCode = .init(value: issued) } else { dismiss() }
                    }
                }
                .disabled(method == .code ? code.count < 8 : emailCode.isEmpty)
            } footer: {
                Text(l.t("account.recover.othersSignedOut"))
            }
        }
        .navigationTitle(l.t("account.recover.title"))
        .disabled(busy)
        .sheet(item: $newCode, onDismiss: { dismiss() }) { RecoveryCodeSheet(code: $0) }
    }

    private func run(_ action: @escaping () async throws -> Void) {
        Task {
            busy = true
            error = nil
            defer { busy = false }
            do { try await action() } catch { self.error = error }
        }
    }
}

/// Optional recovery e-mail, verified by a code before the server stores it (encrypted).
struct RecoveryEmailView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(Session.self) private var session

    @State private var email = ""
    @State private var code = ""
    @State private var codeSent = false
    @State private var busy = false
    @State private var error: Error?
    @State private var notice: String?

    var body: some View {
        Form {
            Section {
                Text(l.t("account.recovery.emailLead")).font(.subheadline).foregroundStyle(Theme.secondary)
            }
            if let current = session.me?.recovery.email {
                Section {
                    Text(l.t("account.recovery.emailSet", current))
                    Button(l.t("account.recovery.removeEmail"), role: .destructive) {
                        run {
                            try await app.api.removeRecoveryEmail()
                            try await session.loadMe()
                        }
                    }
                }
            }
            if session.me?.recovery.emailRecoveryAvailable == false {
                Section { Text(l.t("account.recovery.emailUnavailable")).foregroundStyle(Theme.secondary) }
            } else {
                Section(l.t("account.recovery.email")) {
                    TextField("nom@exemple.tn", text: $email)
                        .keyboardType(.emailAddress)
                        .textContentType(.emailAddress)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button(l.t("account.recovery.addEmail")) {
                        run {
                            try await app.api.addRecoveryEmail(email.trimmingCharacters(in: .whitespaces))
                            codeSent = true
                        }
                    }
                    .disabled(!email.contains("@"))
                    if codeSent {
                        TextField(l.t("account.recover.emailCode"), text: $code).textContentType(.oneTimeCode)
                        Button(l.t("account.recovery.confirmEmail")) {
                            run {
                                try await app.api.confirmRecoveryEmail(email.trimmingCharacters(in: .whitespaces), code: code)
                                try await session.loadMe()
                                notice = l.t("account.recovery.emailSaved")
                                codeSent = false
                                email = ""
                                code = ""
                            }
                        }
                        .disabled(code.isEmpty)
                    }
                }
            }
            if let notice { Section { Text(notice).foregroundStyle(Theme.success) } }
            if let error { Section { Text(l.message(for: error)).foregroundStyle(Theme.error) } }
        }
        .navigationTitle(l.t("account.recovery.emailHeading"))
        .disabled(busy)
    }

    private func run(_ action: @escaping () async throws -> Void) {
        Task {
            busy = true
            error = nil
            defer { busy = false }
            do { try await action() } catch { self.error = error }
        }
    }
}

/// Own reports, with status filter and withdrawal (mockup 11).
struct MyReportsView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference

    enum Filter: Hashable { case all, published, pending }
    @State private var filter: Filter = .all
    @State private var items: [OwnReport] = []
    @State private var total = 0
    @State private var page = 0
    @State private var loading = false
    @State private var error: Error?
    @State private var withdrawing: OwnReport?

    var body: some View {
        List {
            Section {
                Picker("", selection: $filter) {
                    Text(l.t("myReports.filter.all")).tag(Filter.all)
                    Text(l.t("status.PUBLISHED")).tag(Filter.published)
                    Text(l.t("status.PENDING")).tag(Filter.pending)
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
            }
            if let error {
                Section { ErrorBanner(message: l.message(for: error)) { Task { await load(reset: true) } } }
            }
            if !loading && visible.isEmpty && error == nil {
                Section { Text(l.t("account.reports.empty")).foregroundStyle(Theme.secondary) }
            }
            Section {
                ForEach(visible) { report in
                    OwnReportRow(report: report)
                        .swipeActions {
                            // the server refuses once the report is more than 30 days old
                            if report.withdrawable ?? (report.status == .published || report.status == .pending) {
                                Button(l.t("account.reports.withdraw"), role: .destructive) { withdrawing = report }
                            }
                        }
                }
                if items.count < total {
                    Button(l.t("account.reports.more")) { Task { await load(reset: false) } }
                }
            } footer: {
                Text(l.t("myReports.footer"))
            }
        }
        .navigationTitle(l.t("account.reports.title"))
        .overlay { if loading && items.isEmpty { ProgressView() } }
        .refreshable { await load(reset: true) }
        .task(id: l.language) { await load(reset: true) }
        .confirmationDialog(l.t("account.reports.withdrawConfirm"), isPresented: Binding(
            get: { withdrawing != nil }, set: { if !$0 { withdrawing = nil } }), titleVisibility: .visible) {
            Button(l.t("account.reports.withdraw"), role: .destructive) {
                guard let report = withdrawing else { return }
                Task {
                    do {
                        try await app.api.withdrawReport(id: report.id)
                        await load(reset: true)
                    } catch {
                        self.error = error
                    }
                }
            }
        }
    }

    private var visible: [OwnReport] {
        switch filter {
        case .all: items
        case .published: items.filter { $0.status == .published }
        case .pending: items.filter { $0.status == .pending }
        }
    }

    private func load(reset: Bool) async {
        loading = true
        defer { loading = false }
        do {
            let next = reset ? 0 : page + 1
            let result = try await app.api.myReports(page: next)
            items = reset ? result.items : items + result.items
            page = next
            total = result.totalItems
            error = nil
        } catch {
            self.error = error
        }
    }
}

private struct OwnReportRow: View {
    @Environment(Localizer.self) private var l
    @Environment(ReferenceData.self) private var reference
    let report: OwnReport

    var body: some View {
        let type = reference.type(report.incidentType)
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text(title(type)).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.ink)
                Spacer()
                ReliabilityBadge(level: report.reliabilityLevel)
                StatusPill(status: report.status)
            }
            Text(subtitle).font(.caption).foregroundStyle(Theme.secondary)
            if let description = report.description {
                Text(description).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
            }
        }
        .padding(.vertical, 4)
    }

    private func title(_ type: IncidentType?) -> String {
        let label = type?.label ?? report.incidentType
        if let plate = report.plate { return "\(label) · \(Plate.display(Plate.normalize(plate) ?? plate))" }
        if let number = report.taxiNumber { return "\(label) · \(l.t("taxi.numberShort", number))" }
        return label
    }

    private var subtitle: String {
        var parts: [String] = []
        if let area = report.area?.name ?? report.governorate?.name { parts.append(area) }
        if let date = report.occurredAt { parts.append(l.dateTime(date)) }
        if let mode = report.locationMode { parts.append(l.t("precision.\(mode.rawValue)")) }
        return parts.joined(separator: " · ")
    }
}

/// Signed-in devices; revoking one signs it out for good.
struct DevicesView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @State private var devices: [Device] = []
    @State private var error: Error?

    var body: some View {
        List {
            if let error { Section { ErrorBanner(message: l.message(for: error)) } }
            ForEach(devices) { device in
                HStack {
                    Image(systemName: device.platform == .web ? "globe" : "iphone")
                    VStack(alignment: .leading, spacing: 2) {
                        Text(l.t("platform.\(device.platform?.rawValue ?? "WEB")") + (device.current ? " · " + l.t("account.devices.current") : ""))
                        if let used = device.lastUsedAt {
                            Text(l.t("account.devices.lastUsed", l.day(used))).font(.caption).foregroundStyle(Theme.secondary)
                        }
                    }
                    Spacer()
                    if !device.current {
                        Button(l.t("account.devices.revoke"), role: .destructive) {
                            Task {
                                do {
                                    try await app.api.revokeDevice(id: device.id)
                                    await load()
                                } catch { self.error = error }
                            }
                        }
                        .buttonStyle(.borderless)
                    }
                }
            }
        }
        .navigationTitle(l.t("account.devices.title"))
        .task { await load() }
    }

    private func load() async {
        do {
            devices = try await app.api.devices().devices
            error = nil
        } catch {
            self.error = error
        }
    }
}

/// Declares a CIN or student card to make the user's reports more credible. The number is sent once and never
/// shown again: the server keeps only a keyed hash, which stops one document from backing several accounts.
struct IdentityDocumentView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(Session.self) private var session

    @State private var type = "CIN"
    @State private var number = ""
    @State private var busy = false
    @State private var error: Error?

    var body: some View {
        Form {
            if let document = session.me?.identityDocument {
                Section {
                    Text(l.t("account.identity.declared", l.t("account.identity.types.\(document.type)"),
                             document.declaredAt.map(l.day) ?? "—"))
                        .foregroundStyle(Theme.success)
                    Button(l.t("account.identity.remove"), role: .destructive) {
                        run {
                            try await app.api.removeIdentityDocument()
                            try await session.loadMe()
                        }
                    }
                }
            } else {
                Section {
                    Picker(l.t("account.identity.type"), selection: $type) {
                        Text(l.t("account.identity.types.CIN")).tag("CIN")
                        Text(l.t("account.identity.types.STUDENT_CARD")).tag("STUDENT_CARD")
                    }
                    TextField(l.t("account.identity.number"), text: $number)
                        .keyboardType(type == "CIN" ? .numberPad : .asciiCapable)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .accessibilityIdentifier("identity.number")
                    Button(l.t("account.identity.declare")) {
                        run {
                            session.update(try await app.api.declareIdentityDocument(
                                type: type, number: number.trimmingCharacters(in: .whitespaces)))
                            number = "" // never kept on screen once sent
                        }
                    }
                    .disabled(number.trimmingCharacters(in: .whitespaces).isEmpty)
                } footer: {
                    Text(l.t("account.identity.privacy"))
                }
            }
            if let error { Section { Text(l.message(for: error)).foregroundStyle(Theme.error) } }
        }
        .navigationTitle(l.t("account.identity.heading"))
        .disabled(busy)
    }

    private func run(_ action: @escaping () async throws -> Void) {
        Task {
            busy = true
            error = nil
            defer { busy = false }
            do { try await action() } catch { self.error = error }
        }
    }
}
