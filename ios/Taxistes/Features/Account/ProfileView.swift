import SwiftUI

/// The optional anonymous account, preferences and privacy (mockup 12).
struct ProfileView: View {
    @Environment(AppModel.self) private var app
    @Environment(Localizer.self) private var l
    @Environment(Session.self) private var session
    @Environment(Outbox.self) private var outbox

    @State private var busy = false
    @State private var error: Error?
    @State private var recoveryCode: RecoveryCodeSheet.Code?
    @State private var confirmSignOut = false
    @State private var confirmErase = false
    @State private var notice: String?
    @State private var editingPseudonym = false
    @State private var pseudonymInput = ""

    var body: some View {
        List {
            if let notice {
                Section { Label(notice, systemImage: "checkmark.circle").foregroundStyle(Theme.success) }
            }
            if let error {
                Section { ErrorBanner(message: l.message(for: error)).listRowInsets(EdgeInsets()) }
            }
            if !outbox.pending.isEmpty {
                Section {
                    HStack {
                        Label(l.t("outbox.pending", outbox.pending.count), systemImage: "tray.and.arrow.up")
                        Spacer()
                        Button(l.t("common.retry")) { Task { await outbox.flush() } }
                    }
                }
            }
            if session.isSignedIn {
                signedIn
            } else {
                signedOut
            }
            Section {
                Picker(selection: Binding(get: { l.language }, set: { language in
                    l.language = language
                    if session.isSignedIn { Task { try? await updateLocale(language) } }
                })) {
                    ForEach(AppLanguage.allCases) { Text($0.nativeName).tag($0) }
                } label: {
                    Label(l.t("nav.language"), systemImage: "globe")
                }
                .accessibilityIdentifier("profile.language")
                NavigationLink { AboutView() } label: { Label(l.t("nav.about"), systemImage: "lock.shield") }
                NavigationLink { RightsView() } label: { Label(l.t("help.rights"), systemImage: "book.closed") }
            } header: {
                // the system header grey is too light for the audit
                Text(l.t("profile.preferences")).foregroundStyle(Theme.secondary)
            }
            if session.isSignedIn {
                Section {
                    Button(l.t("account.danger.signOut")) { confirmSignOut = true }
                    Button(l.t("account.danger.erase"), role: .destructive) { confirmErase = true }
                } footer: {
                    Text(l.t("account.danger.eraseFooter"))
                }
            }
        }
        .navigationTitle(l.t("nav.profile"))
        .disabled(busy)
        .overlay { if busy { ProgressView() } }
        .task(id: session.isSignedIn) {
            if session.isSignedIn { _ = try? await session.loadMe() }
        }
        .sheet(item: $recoveryCode) { RecoveryCodeSheet(code: $0) }
        .alert(l.t("account.pseudonym.label"), isPresented: $editingPseudonym) {
            TextField(l.t("account.pseudonym.label"), text: $pseudonymInput)
                .onChange(of: pseudonymInput) { _, value in
                    // profile names hold no spaces: they become _ as the user types
                    let cleaned = String(value.replacingOccurrences(of: " ", with: "_").prefix(24))
                    if cleaned != value { pseudonymInput = cleaned }
                }
            Button(l.t("common.save")) {
                // the server tidies the name up, or refuses it when unfit or already taken
                let name = pseudonymInput.trimmingCharacters(in: .whitespaces)
                run { session.update(try await app.api.updateMe(UpdateMeRequest(pseudonym: name))) }
            }
            Button(l.t("common.cancel"), role: .cancel) {}
        } message: {
            Text(l.t("account.pseudonym.hint"))
        }
        .confirmationDialog(l.t("account.danger.signOut"), isPresented: $confirmSignOut, titleVisibility: .visible) {
            Button(l.t("account.danger.signOutConfirm"), role: .destructive) { run { try await session.signOut() } }
        } message: {
            Text(l.t("account.danger.signOutBody"))
        }
        .sheet(isPresented: $confirmErase) {
            EraseAccountSheet { withdraw in
                run {
                    try await session.erase(withdrawReports: withdraw)
                    notice = l.t("account.erased")
                }
            }
        }
    }

    // MARK: Signed out

    @ViewBuilder
    private var signedOut: some View {
        Section {
            VStack(alignment: .leading, spacing: 12) {
                Text(l.t("account.title")).font(.title3.bold())
                Text(l.t("account.lead")).font(.subheadline).foregroundStyle(Theme.secondary)
                ForEach(["own", "noData", "key", "optional"], id: \.self) { key in
                    Label(l.t("account.why.\(key)"), systemImage: "checkmark")
                        .font(.footnote)
                        .foregroundStyle(Theme.ink)
                }
            }
            .padding(.vertical, 6)
            Button {
                run {
                    let code = try await session.register(locale: l.language.apiCode)
                    if !code.isEmpty { recoveryCode = .init(value: code) }
                }
            } label: {
                Text(l.t("account.create"))
            }
            .buttonStyle(.primary)
            .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
            .accessibilityIdentifier("account.create")
            NavigationLink { RecoverAccountView() } label: { Text(l.t("account.recover.open")) }
        }
    }

    // MARK: Signed in

    @ViewBuilder
    private var signedIn: some View {
        Section {
            HStack(spacing: 14) {
                Text(initials)
                    .font(.headline)
                    .foregroundStyle(Theme.onPrimary)
                    .frame(width: 52, height: 52)
                    .background(Theme.primary, in: .circle)
                VStack(alignment: .leading, spacing: 4) {
                    Text(session.me?.pseudonym ?? "…").font(.title3.bold()).accessibilityIdentifier("account.pseudonym")
                    if let created = session.me?.createdAt {
                        Text(l.t("account.since", l.monthYear(created))).font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
            }
            .padding(.vertical, 4)
            Button(l.t("account.pseudonym.edit")) {
                pseudonymInput = session.me?.pseudonym ?? ""
                editingPseudonym = true
            }
            .accessibilityIdentifier("account.editPseudonym")
            Button(l.t("account.newPseudonym")) {
                run { session.update(try await app.api.updateMe(UpdateMeRequest(regeneratePseudonym: true))) }
            }
            if session.me?.customPseudonym == true {
                Text(l.t("account.pseudonym.customNote")).font(.caption).foregroundStyle(Theme.secondary)
            }
            NavigationLink { MyReportsView() } label: { Label(l.t("account.reports.title"), systemImage: "list.bullet.rectangle") }
                .accessibilityIdentifier("account.myReports")
        }
        Section {
            if let recovery = session.me?.recovery {
                Text(recovery.recoveryCode ? l.t("account.recovery.hasCode") : l.t("account.recovery.noCode"))
                    .font(.footnote).foregroundStyle(Theme.secondary)
            }
            Button(l.t("account.recovery.newCode")) {
                run {
                    recoveryCode = .init(value: try await app.api.newRecoveryCode().recoveryCode)
                    try await session.loadMe()
                }
            }
            NavigationLink { RecoveryEmailView() } label: {
                VStack(alignment: .leading, spacing: 2) {
                    Text(l.t("account.recovery.emailHeading"))
                    Text(session.me?.recovery.email.map { l.t("account.recovery.emailSet", $0) } ?? l.t("account.recovery.noEmail"))
                        .font(.caption).foregroundStyle(Theme.secondary)
                }
            }
        } header: {
            Text(l.t("account.recovery.title"))
        } footer: {
            Text(l.t("account.recovery.lead"))
        }
        Section {
            Label(l.t("account.reliability.email"), systemImage: session.me?.recovery.email == nil ? "circle" : "checkmark.circle.fill")
                .foregroundStyle(session.me?.recovery.email == nil ? Theme.secondary : Theme.success)
            NavigationLink { IdentityDocumentView() } label: {
                Label(l.t("account.reliability.document"),
                      systemImage: session.me?.identityDocument == nil ? "circle" : "checkmark.circle.fill")
                    .foregroundStyle(session.me?.identityDocument == nil ? Theme.ink : Theme.success)
            }
            .accessibilityIdentifier("account.identityDocument")
            Label(l.t("account.reliability.corroboration"), systemImage: "person.2")
                .foregroundStyle(Theme.secondary)
        } header: {
            Text(l.t("account.reliability.title"))
        } footer: {
            Text(l.t("account.reliability.lead"))
        }
        Section {
            NavigationLink { DevicesView() } label: { Label(l.t("account.devices.title"), systemImage: "iphone") }
        } footer: {
            Text(session.usesSecureEnclave ? l.t("account.key.secureEnclave") : l.t("account.key.software"))
        }
    }

    private var initials: String {
        String((session.me?.pseudonym ?? "?").split(whereSeparator: { $0 == "_" || $0 == " " }).compactMap(\.first).prefix(2)).uppercased()
    }

    private func updateLocale(_ language: AppLanguage) async throws {
        session.update(try await app.api.updateMe(UpdateMeRequest(locale: language.apiCode)))
    }

    private func run(_ action: @escaping () async throws -> Void) {
        Task {
            busy = true
            error = nil
            notice = nil
            defer { busy = false }
            do { try await action() } catch { self.error = error }
        }
    }
}

/// Shows a fresh recovery code once (it is never shown again).
struct RecoveryCodeSheet: View {
    struct Code: Identifiable {
        let value: String
        var id: String { value }
    }

    @Environment(Localizer.self) private var l
    @Environment(\.dismiss) private var dismiss
    let code: Code
    @State private var copied = false

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Text(l.t("account.recovery.codeTitle")).font(.title2.bold())
            Text(l.t("account.recovery.codeBody")).font(.subheadline).foregroundStyle(Theme.secondary)
            Text(code.value)
                .font(.system(.title2, design: .monospaced).weight(.semibold))
                .textSelection(.enabled)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 18)
                .background(Theme.surface, in: .rect(cornerRadius: Theme.cardRadius))
                .overlay(RoundedRectangle(cornerRadius: Theme.cardRadius).stroke(Theme.border))
                .environment(\.layoutDirection, .leftToRight)
                .accessibilityIdentifier("recovery.code")
            Button(copied ? l.t("common.copied") : l.t("common.copy")) {
                UIPasteboard.general.setItems([[UIPasteboard.typeAutomatic: code.value]],
                                              options: [.localOnly: true, .expirationDate: Date().addingTimeInterval(120)])
                copied = true
            }
            .buttonStyle(.secondary)
            Spacer()
            Button(l.t("account.recovery.saved")) { dismiss() }
                .buttonStyle(.primary)
                .accessibilityIdentifier("recovery.saved")
        }
        .padding(Theme.gutter)
        .background(Theme.background)
        .interactiveDismissDisabled()
    }
}

private struct EraseAccountSheet: View {
    @Environment(Localizer.self) private var l
    @Environment(\.dismiss) private var dismiss
    let onConfirm: (Bool) -> Void
    @State private var withdraw = false

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(l.t("account.danger.erase")).font(.title2.bold())
            Text(l.t("account.danger.eraseBody")).font(.subheadline).foregroundStyle(Theme.secondary)
            Toggle(l.t("account.danger.withdrawToo"), isOn: $withdraw).tint(Theme.error)
            Spacer()
            Button(l.t("account.danger.eraseConfirm")) {
                dismiss()
                onConfirm(withdraw)
            }
            .buttonStyle(.destructive)
            Button(l.t("common.cancel")) { dismiss() }.frame(maxWidth: .infinity)
        }
        .padding(Theme.gutter)
        .presentationDetents([.medium])
    }
}
