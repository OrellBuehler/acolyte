import Observation
import SwiftUI

@MainActor
@Observable
final class AiApprovalsStore {
    private(set) var info: AiApprovalsInfo = .initial

    private let driver = SDKClient.shared.makeAiApprovals()

    func watch() async {
        await driver.watch { [weak self] value in
            self?.info = value
        }
    }

    func load() async {
        await driver.load()
    }

    func refresh() async {
        await driver.refresh()
    }

    func decide(_ token: String, allow: Bool) {
        let driver = self.driver
        Task { await driver.decide(token, allow: allow) }
    }
}

struct AiApprovalsView: View {
    @State private var store = AiApprovalsStore()

    var body: some View {
        let info = store.info
        StatusContent(load: info.load, isEmpty: info.rows.isEmpty, reload: { await store.refresh() }) {
            EmptyStateView(
                title: L10n.tr("approvals.none"),
                message: L10n.tr(info.enabled ? "approvals.none.body" : "approvals.off"),
                systemImage: "checkmark.circle"
            )
        } content: {
            List {
                if !info.enabled {
                    NoticeBanner(text: L10n.tr("approvals.off"))
                        .listRowSeparator(.hidden)
                }
                if let error = info.actionError {
                    NoticeBanner(text: MyErrorText.text(error))
                        .listRowSeparator(.hidden)
                }
                Section {
                    ForEach(info.rows) { row in
                        ApprovalRow(row: row, enabled: info.canDecide) { allow in
                            store.decide(row.token, allow: allow)
                        }
                    }
                } footer: {
                    Text(L10n.tr("approvals.intro"))
                }
            }
            .refreshable { await store.refresh() }
        }
        .navigationTitle(L10n.tr("approvals.title"))
        .task { await store.watch() }
        .task { await store.load() }
    }
}

private struct ApprovalRow: View {
    let row: AiApprovalRowInfo
    let enabled: Bool
    let decide: (Bool) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.small) {
            Text(title)
                .font(.headline)
            if let args = row.args {
                Text(args)
                    .font(.footnote.monospaced())
                    .textSelection(.enabled)
                    .padding(Theme.Spacing.small)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Theme.surfaceRaised, in: RoundedRectangle(cornerRadius: Theme.Radius.card, style: .continuous))
            }
            Text(detail)
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
            if row.approved {
                Text(L10n.tr("approvals.approved"))
                    .font(.callout)
            } else if row.denied {
                Text(L10n.tr("approvals.denied"))
                    .font(.callout)
            } else {
                HStack(spacing: Theme.Spacing.medium) {
                    Button(L10n.tr("approvals.approve")) { decide(true) }
                        .buttonStyle(.borderedProminent)
                    Button(L10n.tr("approvals.deny")) { decide(false) }
                        .buttonStyle(.bordered)
                }
                .disabled(!enabled)
            }
        }
        .padding(.vertical, Theme.Spacing.xSmall)
    }

    private var title: String {
        switch row.kind {
        case .pluginTool: L10n.format("approvals.plugin.tool", row.subject)
        case .askShow: L10n.format("approvals.ask.show", row.subject)
        case .askMovie: L10n.format("approvals.ask.movie", row.subject)
        }
    }

    private var detail: String {
        let client = row.client.isEmpty ? L10n.tr("approvals.an.app") : row.client
        return L10n.format("approvals.via", client) + " · " + L10n.format("approvals.waits", row.minutes)
    }
}
