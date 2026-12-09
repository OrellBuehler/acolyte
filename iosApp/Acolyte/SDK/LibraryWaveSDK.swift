@preconcurrency import shared
import Foundation

enum LibraryStatsCheckResultID: String, Hashable, Sendable {
    case failed
    case missing
    case unsupported
    case read
}

enum LibraryTagsModeID: String, Hashable, Sendable, Identifiable {
    case add
    case remove
    case replace

    var id: String { rawValue }
}

struct LibraryStatsFileRowInfo: Hashable, Sendable, Identifiable {
    let id: Int64
    let titleId: Int64
    let title: String
    let path: String
    let size: Int64
}

struct LibraryStatsCheckRowInfo: Hashable, Sendable, Identifiable {
    let id: Int64
    let title: String
    let path: String
    let details: String
}

struct LibraryStatsCheckGroupInfo: Hashable, Sendable, Identifiable {
    let result: LibraryStatsCheckResultID
    let files: [LibraryStatsCheckRowInfo]

    var id: String { result.rawValue }
}

struct LibraryStatsFilesInfo: Hashable, Sendable {
    let kind: String
    let fact: String
    let bucket: String
    let total: Int
    let rows: [LibraryStatsFileRowInfo]
    let hasMore: Bool
    let loading: Bool
    let error: ErrorInfo?
    let checking: Bool
    let checkedCount: Int
    let groups: [LibraryStatsCheckGroupInfo]
    let canCheck: Bool
}

extension Mapping {
    static func libraryStatsFiles(_ files: StatsFilesState) -> LibraryStatsFilesInfo {
        let rows = files.rows.map { row in
            LibraryStatsFileRowInfo(id: row.id, titleId: row.titleId, title: row.title, path: row.path, size: row.size)
        }
        let groups = files.groups.map { group in
            LibraryStatsCheckGroupInfo(
                result: LibraryStatsCheckResultID(rawValue: key(group.result)) ?? .failed,
                files: group.files.map { row in
                    LibraryStatsCheckRowInfo(id: row.id, title: row.title, path: row.path, details: row.details)
                }
            )
        }
        return LibraryStatsFilesInfo(
            kind: files.kind,
            fact: files.fact,
            bucket: files.bucket,
            total: Int(files.total),
            rows: rows,
            hasMore: files.hasMore,
            loading: files.loading,
            error: error(files.error),
            checking: files.checking,
            checkedCount: files.checked.count,
            groups: groups,
            canCheck: files.canCheck
        )
    }

    static func kotlinTagsMode(_ mode: LibraryTagsModeID) -> TagsMode {
        switch mode {
        case .add: TagsMode.add
        case .remove: TagsMode.remove
        case .replace: TagsMode.replace
        }
    }
}
