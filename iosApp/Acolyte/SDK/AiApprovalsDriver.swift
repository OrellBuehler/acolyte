@preconcurrency import shared
import Foundation

extension Mapping {
    static func aiApprovals(_ s: AiApprovalsState) -> AiApprovalsInfo {
        AiApprovalsInfo(
            load: load(s.status),
            enabled: s.enabled,
            rows: s.rows.map { row in
                AiApprovalRowInfo(
                    token: row.token,
                    kind: AiApprovalKindInfo(rawValue: key(row.kind)) ?? .askMovie,
                    subject: row.subject,
                    client: row.client,
                    minutes: Int(row.minutes),
                    args: row.shownArgs,
                    approved: row.approved,
                    denied: row.denied
                )
            },
            canDecide: s.canDecide,
            actionError: error(s.actionError)
        )
    }
}

final class AiApprovalsDriver: @unchecked Sendable {
    private let presenter: AiApprovalsPresenter

    init(presenter: AiApprovalsPresenter) {
        self.presenter = presenter
    }

    func watch(deliver: @MainActor @Sendable (AiApprovalsInfo) -> Void) async {
        for await state in presenter.state {
            let mapped = Mapping.aiApprovals(state)
            await deliver(mapped)
        }
    }

    func load() async {
        do {
            try await presenter.load()
        } catch {}
    }

    func refresh() async {
        do {
            try await presenter.refresh()
        } catch {}
    }

    func decide(_ token: String, allow: Bool) async {
        do {
            try await presenter.decide(token: token, allow: allow)
        } catch {}
    }
}
