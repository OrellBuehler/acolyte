import Foundation

struct RelinkFolderInfo: Identifiable, Hashable, Sendable {
    let folder: String
    let found: Int

    var id: String { folder }
}

struct RelinkInfo: Hashable, Sendable {
    let label: String
    let folderName: String
    let found: [RelinkFolderInfo]
    let missing: Int
    let folder: String
    let saving: Bool
    let error: ErrorInfo?
    let done: Bool
    let canSave: Bool
}
