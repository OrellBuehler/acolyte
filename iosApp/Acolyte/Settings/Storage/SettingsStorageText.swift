import Foundation

enum SettingsStorageText {
    static let ranges = [1, 3, 7, 30, 0]

    private static let mbPerGb = 1024

    static func partLabel(_ row: StoragePartRowInfo) -> String {
        switch row.part {
        case .metadata: L10n.tr("settings.storage.part.metadata")
        case .explore: L10n.tr("settings.storage.part.explore")
        case .artwork: L10n.tr("settings.storage.part.artwork")
        case .history: L10n.tr("settings.storage.part.history")
        case .backups: L10n.tr("settings.storage.part.backups")
        case .library: L10n.tr("settings.storage.part.library")
        case .other: row.wire
        }
    }

    static func about(_ part: StoragePartID) -> String? {
        switch part {
        case .metadata: L10n.tr("settings.storage.about.metadata")
        case .explore: L10n.tr("settings.storage.about.explore")
        case .artwork: L10n.tr("settings.storage.about.artwork")
        case .history: L10n.tr("settings.storage.about.history")
        case .backups: L10n.tr("settings.storage.about.backups")
        case .library: L10n.tr("settings.storage.about.library")
        case .other: nil
        }
    }

    static func limit(_ limit: StorageLimitID, _ value: Int) -> String {
        switch limit {
        case .metadataMb:
            if value == 0 { return L10n.tr("settings.storage.no.limit") }
            if value >= mbPerGb, value % mbPerGb == 0 { return L10n.format("settings.controls.gb", value / mbPerGb) }
            return L10n.format("settings.storage.mb", value)
        case .artworkGb:
            return L10n.format("settings.controls.gb", value)
        case .historyRoutineDays:
            return SettingsControlsText.keep(value)
        }
    }

    static func limitLabel(_ limit: StorageLimitID) -> String {
        switch limit {
        case .historyRoutineDays: L10n.tr("settings.storage.keep.routine")
        case .metadataMb, .artworkGb: L10n.tr("settings.storage.limit")
        }
    }

    static func range(_ days: Int) -> String {
        switch days {
        case 0: L10n.tr("settings.storage.everything")
        case 1: L10n.tr("settings.storage.last.day")
        default: L10n.format("settings.storage.last.days", days)
        }
    }

    static func confirm(_ row: StoragePartRowInfo) -> String {
        let part = partLabel(row)
        if row.rangeDays == 0 { return L10n.format("settings.storage.confirm.all", part) }
        return L10n.format("settings.storage.confirm.days", part, range(row.rangeDays))
    }

    static func notice(_ notice: StorageNoticeInfo) -> String {
        switch notice.kind {
        case .limitSaved:
            return L10n.tr("settings.storage.limit.saved")
        case .limitFailed:
            return SettingsServerWords.withError(L10n.tr("settings.storage.couldnt.save"), notice.error)
        case .cleared:
            return L10n.plural("settings.storage.cleared", Int(clamping: notice.count))
        case .clearFailed:
            return SettingsServerWords.withError(L10n.tr("settings.storage.couldnt.clear"), notice.error)
        case .shrunk:
            return L10n.tr("settings.storage.shrunk")
        case .shrinkFailed:
            return SettingsServerWords.withError(L10n.tr("settings.storage.couldnt.shrink"), notice.error)
        case .noRoom:
            return L10n.tr("settings.storage.couldnt.shrink") + ": " + L10n.tr("settings.storage.no.room")
        }
    }

    static func strategy(_ strategy: StorageStrategyID) -> String {
        switch strategy {
        case .mostFree: L10n.tr("settings.storage.strategy.most.free")
        case .mostFreePercent: L10n.tr("settings.storage.strategy.most.free.percent")
        case .roundRobin: L10n.tr("settings.storage.strategy.round.robin")
        case .manual: L10n.tr("settings.storage.strategy.manual")
        }
    }

    static func strategyHint(_ strategy: StorageStrategyID) -> String {
        switch strategy {
        case .mostFree: L10n.tr("settings.storage.strategy.hint.most.free")
        case .mostFreePercent: L10n.tr("settings.storage.strategy.hint.most.free.percent")
        case .roundRobin: L10n.tr("settings.storage.strategy.hint.round.robin")
        case .manual: L10n.tr("settings.storage.strategy.hint.manual")
        }
    }

    static func kind(_ kind: String) -> String {
        switch kind {
        case "show": L10n.tr("library.kind.show")
        case "music": L10n.tr("library.kind.music")
        default: L10n.tr("library.kind.movie")
        }
    }

    static func place(_ line: StoragePlaceLineInfo) -> String {
        switch line.place {
        case .first: L10n.tr("settings.storage.groups.place.first")
        case .folder: L10n.format("settings.storage.groups.place.folder", line.folder, line.group)
        case .pick: L10n.format("settings.storage.groups.place.pick", line.group)
        case .nothing: L10n.tr("settings.storage.groups.place.none")
        }
    }
}
