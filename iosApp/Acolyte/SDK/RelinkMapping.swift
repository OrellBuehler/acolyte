@preconcurrency import shared
import Foundation

extension Mapping {
    static func relink(_ s: RelinkState) -> RelinkInfo {
        RelinkInfo(
            label: s.label,
            folderName: s.folderName,
            found: s.found.map { RelinkFolderInfo(folder: $0.folder, found: Int($0.found)) },
            missing: Int(s.missing),
            folder: s.folder,
            saving: s.saving,
            error: error(s.error),
            done: s.done,
            canSave: s.canSave
        )
    }
}
