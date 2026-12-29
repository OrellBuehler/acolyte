import Foundation

enum CleanupStateID: String, Hashable, Sendable {
    case preview
    case on
    case off
}

enum CleanupLineKindID: String, Hashable, Sendable {
    case finished
    case lastWatched = "lastwatched"
    case addedUnwatched = "addedunwatched"
    case askedBy = "askedby"
    case inCollection = "incollection"
    case keepNewest = "keepnewest"
    case grace
}

enum CleanupNoticeKindID: String, Hashable, Sendable {
    case saved
    case turnedOn = "turnedon"
    case turnedOff = "turnedoff"
    case removed
    case kept
    case unkept
    case needsPreview = "needspreview"
    case failed
}

struct CleanupLinePartInfo: Hashable, Sendable {
    let kind: CleanupLineKindID
    let count: Int
    let name: String
}

struct CleanupRuleInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let name: String
    let kind: String
    let state: CleanupStateID
    let line: [CleanupLinePartInfo]
    let canTurnOn: Bool
    let busy: Bool
}

struct CleanupPersonInfo: Identifiable, Hashable, Sendable {
    let key: String
    let name: String
    let server: String

    var id: String { key }
}

struct CleanupChoiceInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let label: String
}

struct CleanupEditorInfo: Hashable, Sendable {
    let id: Int64
    let isNew: Bool
    let name: String
    let kind: String
    let folder: Int64
    let finished: Bool
    let finishedDays: Int?
    let people: [String]
    let lastWatched: Int?
    let addedUnwatched: Int?
    let askedBy: [Int64]
    let collection: String
    let grace: Int?
    let neverAdd: Bool
    let plexLabel: Bool
    let saving: Bool
    let canSave: Bool
    let error: ErrorInfo?
}

struct CleanupMatchInfo: Identifiable, Hashable, Sendable {
    let titleId: Int64
    let kind: String
    let name: String
    let year: Int
    let bytes: Int64
    let why: [String]
    let skip: String

    var id: Int64 { titleId }
}

struct CleanupPreviewInfo: Hashable, Sendable {
    let name: String
    let loading: Bool
    let error: ErrorInfo?
    let matches: [CleanupMatchInfo]
    let skipped: [CleanupMatchInfo]
    let bytes: Int64
    let folderTitles: Int
    let tooWide: Bool
    let unread: Bool
    let isEmpty: Bool
}

struct CleanupNoticeInfo: Hashable, Sendable {
    let seq: Int
    let kind: CleanupNoticeKindID
    let name: String
    let error: ErrorInfo?
}

struct CleanupRulesInfo: Hashable, Sendable {
    let load: LoadInfo
    let allowed: Bool
    let isEmpty: Bool
    let rows: [CleanupRuleInfo]
    let watchHistory: Bool
    let people: [CleanupPersonInfo]
    let users: [CleanupChoiceInfo]
    let folders: [CleanupChoiceInfo]
    let editor: CleanupEditorInfo?
    let preview: CleanupPreviewInfo?
    let notice: CleanupNoticeInfo?

    static let initial = CleanupRulesInfo(
        load: .loading,
        allowed: true,
        isEmpty: false,
        rows: [],
        watchHistory: false,
        people: [],
        users: [],
        folders: [],
        editor: nil,
        preview: nil,
        notice: nil
    )
}

struct LeavingRowInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let kind: String
    let name: String
    let year: Int
    let bytes: Int64
    let leavesAt: String
    let poster: String?
    let daysLeft: Int
    let busy: Bool
}

struct LeavingSoonInfo: Hashable, Sendable {
    let load: LoadInfo
    let isEmpty: Bool
    let rows: [LeavingRowInfo]
    let canKeep: Bool
    let notice: CleanupNoticeInfo?

    static let initial = LeavingSoonInfo(load: .loading, isEmpty: false, rows: [], canKeep: false, notice: nil)
}

struct TitleKeepInfo: Hashable, Sendable {
    let loaded: Bool
    let keep: Bool
    let leavesAt: String
    let daysLeft: Int
    let canKeep: Bool
    let busy: Bool
    let leaving: Bool
    let visible: Bool
    let notice: CleanupNoticeInfo?

    static let initial = TitleKeepInfo(
        loaded: false,
        keep: false,
        leavesAt: "",
        daysLeft: 0,
        canKeep: false,
        busy: false,
        leaving: false,
        visible: false,
        notice: nil
    )
}
