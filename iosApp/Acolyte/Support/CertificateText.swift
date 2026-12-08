import Foundation

struct CertificateRowText: Identifiable, Sendable {
    let id: String
    let label: String
    let value: String
    let monospaced: Bool
}

struct ForgetPromptText: Sendable {
    let title: String
    let message: String
    let confirm: String
    let cancel: String
}

struct CertificateText: Sendable {
    let title: String
    let message: String
    let warnings: [String]
    let rows: [CertificateRowText]
    let trust: String?
    let decline: String
    let forget: String?
    let forgetPrompt: ForgetPromptText?
    let declineFirst: Bool

    init(_ info: CertificateDetails) {
        let unknown = L10n.tr("cert.unknown")
        var warnings: [String] = []
        if info.expired, let date = info.notAfter {
            warnings.append(L10n.format("cert.warning.expired", Self.date(date)))
        }
        if info.notYetValid, let date = info.notBefore {
            warnings.append(L10n.format("cert.warning.not.yet.valid", Self.date(date)))
        }
        if info.nameMismatch {
            warnings.append(L10n.format("cert.warning.name", info.host))
        }
        if info.selfSigned {
            warnings.append(L10n.tr("cert.warning.self.signed"))
        }
        var rows = [
            CertificateRowText(id: "server", label: L10n.tr("cert.label.server"), value: info.origin, monospaced: false),
            CertificateRowText(
                id: "subject", label: L10n.tr("cert.label.subject"), value: info.subject.isEmpty ? unknown : info.subject, monospaced: false),
            CertificateRowText(
                id: "issuer", label: L10n.tr("cert.label.issuer"), value: info.issuer.isEmpty ? unknown : info.issuer, monospaced: false),
        ]
        if let date = info.notBefore {
            rows.append(CertificateRowText(id: "from", label: L10n.tr("cert.label.valid.from"), value: Self.date(date), monospaced: false))
        }
        if let date = info.notAfter {
            rows.append(CertificateRowText(id: "until", label: L10n.tr("cert.label.valid.until"), value: Self.date(date), monospaced: false))
        }
        rows.append(
            CertificateRowText(
                id: "fingerprint", label: L10n.tr("cert.label.fingerprint"), value: Self.lines(info.sha256), monospaced: true))
        if info.changed && !info.previousSha256.isEmpty {
            rows.append(
                CertificateRowText(
                    id: "previous", label: L10n.tr("cert.label.previous"), value: Self.lines(info.previousSha256), monospaced: true))
        }
        self.warnings = warnings
        self.rows = rows
        if info.previouslyValid {
            title = L10n.tr("cert.title.blocked")
            message = L10n.format("cert.message.blocked", info.origin)
            trust = nil
            decline = L10n.tr("cert.action.close")
            forget = L10n.tr("cert.action.forget")
            forgetPrompt = ForgetPromptText(
                title: L10n.tr("cert.forget.title"),
                message: L10n.format("cert.forget.message", info.origin),
                confirm: L10n.tr("cert.forget.confirm"),
                cancel: L10n.tr("cert.action.cancel"))
            declineFirst = true
        } else if info.changed && info.deviceTrusted {
            title = L10n.tr("cert.title.changed")
            message = L10n.format("cert.message.changed.trusted", info.origin)
            trust = L10n.tr("cert.action.use")
            decline = L10n.tr("cert.action.keep.blocked")
            forget = nil
            forgetPrompt = nil
            declineFirst = true
        } else if info.changed {
            title = L10n.tr("cert.title.changed")
            message = L10n.format("cert.message.changed", info.origin)
            trust = L10n.tr("cert.action.replace")
            decline = L10n.tr("cert.action.keep.blocked")
            forget = nil
            forgetPrompt = nil
            declineFirst = true
        } else {
            title = L10n.tr("cert.title.new")
            message = L10n.format("cert.message.new", info.origin)
            trust = L10n.tr("cert.action.trust")
            decline = L10n.tr("cert.action.cancel")
            forget = nil
            forgetPrompt = nil
            declineFirst = false
        }
    }

    static func lines(_ sha256: String) -> String {
        let pairs = sha256.split(separator: ":").map(String.init)
        return stride(from: 0, to: pairs.count, by: 8)
            .map { pairs[$0..<min($0 + 8, pairs.count)].joined(separator: ":") }
            .joined(separator: "\n")
    }

    private static func date(_ value: Date) -> String {
        value.formatted(date: .abbreviated, time: .omitted)
    }
}
