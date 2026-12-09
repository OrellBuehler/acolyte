import Foundation

enum AiApprovalKindInfo: String, Hashable, Sendable {
    case pluginTool = "plugintool"
    case askShow = "askshow"
    case askMovie = "askmovie"
}

struct AiApprovalRowInfo: Hashable, Sendable, Identifiable {
    let token: String
    let kind: AiApprovalKindInfo
    let subject: String
    let client: String
    let minutes: Int
    let args: String?
    let approved: Bool
    let denied: Bool

    var id: String { token }
}

struct AiApprovalsInfo: Hashable, Sendable {
    let load: LoadInfo
    let enabled: Bool
    let rows: [AiApprovalRowInfo]
    let canDecide: Bool
    let actionError: ErrorInfo?

    static let initial = AiApprovalsInfo(load: .loading, enabled: true, rows: [], canDecide: false, actionError: nil)
}
