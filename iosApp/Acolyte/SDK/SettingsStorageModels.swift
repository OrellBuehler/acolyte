import Foundation

enum StoragePartID: String, CaseIterable, Hashable, Sendable {
    case metadata
    case explore
    case artwork
    case history
    case backups
    case library
    case other
}

enum StorageLimitID: String, Hashable, Sendable {
    case metadataMb = "metadatamb"
    case artworkGb = "artworkgb"
    case historyRoutineDays = "historyroutinedays"
}

enum StorageNoticeKindID: String, Hashable, Sendable {
    case limitSaved = "limitsaved"
    case limitFailed = "limitfailed"
    case cleared
    case clearFailed = "clearfailed"
    case shrunk
    case shrinkFailed = "shrinkfailed"
    case noRoom = "noroom"
}

struct StoragePartRowInfo: Identifiable, Hashable, Sendable {
    let part: StoragePartID
    let wire: String
    let bytes: Int64
    let items: Int64
    let percent: String
    let clearable: Bool
    let canClear: Bool
    let limit: StorageLimitID?
    let limitValue: Int
    let limitChoices: [Int]
    let rangeDays: Int

    var id: String { wire }
}

struct StorageSliceInfo: Identifiable, Hashable, Sendable {
    let id: Int
    let part: StoragePartID
    let start: Double
    let share: Double
}

struct StorageNoticeInfo: Hashable, Sendable {
    let id: Int
    let kind: StorageNoticeKindID
    let count: Int64
    let error: ErrorInfo?
}

struct SettingsStorageInfo: Hashable, Sendable {
    let load: LoadInfo
    let allowed: Bool
    let total: Int64
    let diskFree: Int64
    let reclaimable: Int64
    let parts: [StoragePartRowInfo]
    let slices: [StorageSliceInfo]
    let busyPart: StoragePartID?
    let busyNow: Bool
    let canShrink: Bool
    let shrinking: Bool
    let notice: StorageNoticeInfo?

    static let initial = SettingsStorageInfo(
        load: .loading,
        allowed: true,
        total: 0,
        diskFree: -1,
        reclaimable: 0,
        parts: [],
        slices: [],
        busyPart: nil,
        busyNow: false,
        canShrink: false,
        shrinking: false,
        notice: nil
    )
}

enum StorageStrategyID: String, CaseIterable, Hashable, Sendable, Identifiable {
    case mostFree = "mostfree"
    case mostFreePercent = "mostfreepercent"
    case roundRobin = "roundrobin"
    case manual

    var id: Self { self }
}

enum StoragePlaceKindID: String, Hashable, Sendable {
    case first
    case folder
    case pick
    case nothing = "none"
}

struct StorageFolderInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let kind: String
    let label: String
    let path: String
}

struct StorageGroupRowInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let name: String
    let strategy: StorageStrategyID
    let minFreeSpace: Int64
    let enabled: Bool
    let folders: [StorageFolderInfo]
    let position: Int
    let canUp: Bool
    let canDown: Bool
}

struct StoragePlaceLineInfo: Identifiable, Hashable, Sendable {
    let kind: String
    let place: StoragePlaceKindID
    let folder: String
    let group: String

    var id: String { kind }
}

struct StorageEditorFolderInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let kind: String
    let label: String
    let path: String
    let otherGroup: String
    let picked: Bool
    let locked: Bool
}

struct StorageGroupEditorInfo: Hashable, Sendable {
    let id: Int64
    let isNew: Bool
    let name: String
    let strategy: StorageStrategyID
    let minFreeGb: String
    let minFreeValid: Bool
    let enabled: Bool
    let choices: [StorageEditorFolderInfo]
    let order: [StorageEditorFolderInfo]
    let saving: Bool
    let canSave: Bool
    let error: ErrorInfo?
}

struct SettingsStorageGroupsInfo: Hashable, Sendable {
    let load: LoadInfo
    let allowed: Bool
    let canEdit: Bool
    let on: Bool
    let groups: [StorageGroupRowInfo]
    let places: [StoragePlaceLineInfo]
    let editor: StorageGroupEditorInfo?
    let busy: Bool
    let error: ErrorInfo?
    let savedCount: Int

    static let initial = SettingsStorageGroupsInfo(
        load: .loading,
        allowed: true,
        canEdit: false,
        on: false,
        groups: [],
        places: [],
        editor: nil,
        busy: false,
        error: nil,
        savedCount: 0
    )
}
