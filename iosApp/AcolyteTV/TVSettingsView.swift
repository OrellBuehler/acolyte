import SwiftUI

struct TVSettingsView: View {
    let account: AccountInfo
    @Environment(TVAppModel.self) private var model
    @State private var confirmSignOut = false
    @State private var confirmRemoveTrust = false

    var body: some View {
        Form {
            Section {
                LabeledContent(L10n.tr("tv.settings.server"), value: account.serverName.isEmpty ? account.serverURL : account.serverName)
                LabeledContent(
                    L10n.tr("tv.settings.account"),
                    value: account.displayName.isEmpty ? account.userName : account.displayName
                )
                let off = TVSections.off(for: account)
                if !off.isEmpty {
                    LabeledContent(L10n.tr("section.off"), value: off.map(\.title).joined(separator: ", "))
                }
            }
            if let pin = model.trustedCertificate {
                Section(L10n.tr("cert.settings.title")) {
                    Text(L10n.format("cert.settings.summary", pin.origin))
                    Text(CertificateText.lines(pin.sha256))
                        .font(.system(.callout, design: .monospaced))
                        .foregroundStyle(Theme.textMuted)
                    Button(L10n.tr("cert.remove"), role: .destructive) {
                        confirmRemoveTrust = true
                    }
                }
            }
            Section {
                Button(L10n.tr("tv.settings.sign.out"), role: .destructive) {
                    confirmSignOut = true
                }
            }
            Section {
                Text(L10n.tr("tv.settings.privacy"))
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
            }
        }
        .confirmationDialog(L10n.tr("cert.remove.title"), isPresented: $confirmRemoveTrust) {
            Button(L10n.tr("cert.remove.confirm"), role: .destructive) { model.removeCertificateTrust() }
        } message: {
            Text(L10n.format("cert.remove.message", model.trustedCertificate?.origin ?? ""))
        }
        .confirmationDialog(L10n.tr("account.sign.out.title"), isPresented: $confirmSignOut) {
            Button(L10n.tr("account.sign.out"), role: .destructive) { model.signOut() }
        } message: {
            Text(L10n.tr("account.sign.out.message"))
        }
    }
}
