@preconcurrency import shared
import Foundation

extension Mapping {
    static func settingsStorage(_ s: SettingsStorageState) -> SettingsStorageInfo {
        SettingsStorageInfo(
            load: load(s.status),
            allowed: s.allowed,
            total: s.total,
            diskFree: s.diskFree,
            reclaimable: s.reclaimable,
            parts: s.parts.map { storagePartRow($0) },
            slices: s.slices.enumerated().map { storageSlice($0.offset, $0.element) },
            busyPart: StoragePartID(rawValue: s.busy.lowercased()),
            busyNow: s.busyNow,
            canShrink: s.canShrink,
            shrinking: s.shrinking,
            notice: s.notice.map { storageNotice($0) }
        )
    }

    private static func storagePartRow(_ r: SettingsStoragePartRow) -> StoragePartRowInfo {
        StoragePartRowInfo(
            part: StoragePartID(rawValue: key(r.part)) ?? .other,
            wire: r.wire,
            bytes: r.bytes,
            items: r.items,
            percent: r.percent,
            clearable: r.clearable,
            canClear: r.canClear,
            limit: r.limit.flatMap { StorageLimitID(rawValue: key($0)) },
            limitValue: Int(r.limitValue),
            limitChoices: r.limitChoices.map { Int($0.intValue) },
            rangeDays: Int(r.rangeDays)
        )
    }

    private static func storageSlice(_ index: Int, _ s: SettingsStorageSlice) -> StorageSliceInfo {
        StorageSliceInfo(
            id: index,
            part: StoragePartID(rawValue: key(s.part)) ?? .other,
            start: s.start,
            share: s.share
        )
    }

    private static func storageNotice(_ n: SettingsStorageNotice) -> StorageNoticeInfo {
        StorageNoticeInfo(
            id: Int(n.id),
            kind: StorageNoticeKindID(rawValue: key(n.kind)) ?? .limitSaved,
            count: n.count,
            error: error(n.error)
        )
    }

    static func settingsStorageGroups(_ s: SettingsStorageGroupsState) -> SettingsStorageGroupsInfo {
        SettingsStorageGroupsInfo(
            load: load(s.status),
            allowed: s.allowed,
            canEdit: s.canEdit,
            on: s.on,
            groups: s.groups.map { storageGroupRow($0) },
            places: s.places.map { storagePlaceLine($0) },
            editor: s.editor.map { storageEditor($0) },
            busy: s.busy,
            error: error(s.error),
            savedCount: Int(s.savedCount)
        )
    }

    private static func storageGroupRow(_ g: SettingsStorageGroupRow) -> StorageGroupRowInfo {
        StorageGroupRowInfo(
            id: g.id,
            name: g.name,
            strategy: StorageStrategyID(rawValue: key(g.strategy)) ?? .mostFree,
            minFreeSpace: g.minFreeSpace,
            enabled: g.enabled,
            folders: g.folders.map { StorageFolderInfo(id: $0.id, kind: $0.kind, label: $0.label, path: $0.path) },
            position: Int(g.position),
            canUp: g.canUp,
            canDown: g.canDown
        )
    }

    private static func storagePlaceLine(_ l: SettingsStoragePlaceLine) -> StoragePlaceLineInfo {
        StoragePlaceLineInfo(
            kind: l.kind,
            place: StoragePlaceKindID(rawValue: key(l.place)) ?? .nothing,
            folder: l.folder,
            group: l.group
        )
    }

    private static func storageEditorFolder(_ f: SettingsStorageEditorFolder) -> StorageEditorFolderInfo {
        StorageEditorFolderInfo(
            id: f.id,
            kind: f.kind,
            label: f.label,
            path: f.path,
            otherGroup: f.otherGroup,
            picked: f.picked,
            locked: f.locked
        )
    }

    private static func storageEditor(_ e: SettingsStorageGroupEditor) -> StorageGroupEditorInfo {
        StorageGroupEditorInfo(
            id: e.id,
            isNew: e.isNew,
            name: e.name,
            strategy: StorageStrategyID(rawValue: key(e.strategy)) ?? .mostFree,
            minFreeGb: e.minFreeGb,
            minFreeValid: e.minFreeValid,
            enabled: e.enabled,
            choices: e.choices.map { storageEditorFolder($0) },
            order: e.order.map { storageEditorFolder($0) },
            saving: e.saving,
            canSave: e.canSave,
            error: error(e.error)
        )
    }

    static func kotlinStoragePart(_ p: StoragePartID) -> SettingsStoragePart {
        switch p {
        case .metadata: SettingsStoragePart.metadata
        case .explore: SettingsStoragePart.explore
        case .artwork: SettingsStoragePart.artwork
        case .history: SettingsStoragePart.history
        case .backups: SettingsStoragePart.backups
        case .library: SettingsStoragePart.library
        case .other: SettingsStoragePart.other
        }
    }

    static func kotlinStorageLimit(_ l: StorageLimitID) -> SettingsStorageLimit {
        switch l {
        case .metadataMb: SettingsStorageLimit.metadataMb
        case .artworkGb: SettingsStorageLimit.artworkGb
        case .historyRoutineDays: SettingsStorageLimit.historyRoutineDays
        }
    }

    static func kotlinStorageStrategy(_ s: StorageStrategyID) -> SettingsStorageStrategy {
        switch s {
        case .mostFree: SettingsStorageStrategy.mostFree
        case .mostFreePercent: SettingsStorageStrategy.mostFreePercent
        case .roundRobin: SettingsStorageStrategy.roundRobin
        case .manual: SettingsStorageStrategy.manual
        }
    }
}
