@preconcurrency import shared
import Foundation

extension Mapping {
    static func settingsKeysNotice(_ n: SettingsKeysNotice?) -> SettingsKeysNoticeInfo? {
        guard let n else { return nil }
        return SettingsKeysNoticeInfo(
            seq: Int(n.seq),
            kind: SettingsKeysNoticeKindInfo(rawValue: key(n.kind)) ?? .keyMakeFailed,
            name: n.name,
            error: error(n.error),
            detail: n.detail
        )
    }

    static func settingsKeysFresh(_ f: SettingsKeysFresh?) -> SettingsKeysFreshInfo? {
        guard let f else { return nil }
        return SettingsKeysFreshInfo(id: f.id, name: f.name, key: f.key)
    }

    static func settingsSeerrCard(_ c: SettingsSeerrCard?) -> SettingsSeerrCardInfo? {
        guard let c else { return nil }
        let sides = c.sides.map { side in
            SettingsSeerrSideInfo(
                side: side.side,
                path: side.path,
                hasKey: side.hasKey,
                hint: side.hint,
                owner: side.owner,
                ownerActive: side.ownerActive,
                lastUsedAt: side.lastUsedAt.flatMap { Format.date(iso: $0) },
                busy: side.busy
            )
        }
        let sent = c.sent.map { row in
            SettingsSeerrSentInfo(
                key: row.key,
                name: row.name,
                kind: row.kind,
                side: row.side,
                updatedAt: Format.date(iso: row.updatedAt)
            )
        }
        return SettingsSeerrCardInfo(enabled: c.enabled, deleteFiles: c.deleteFiles, sides: sides, sent: sent)
    }

    static func settingsKeyRow(_ k: AccountKey) -> SettingsKeysRowInfo {
        SettingsKeysRowInfo(
            id: k.id,
            label: k.label,
            hint: k.hint,
            createdAt: Format.date(iso: k.createdAt),
            lastUsedAt: Format.date(iso: k.lastUsedAt),
            owner: k.owner
        )
    }

    static func keyScope(_ scope: MyKeyScopeKind) -> AccountKeyScope {
        switch scope {
        case .readWrite: .readWrite
        case .read: .read
        case .all: .all
        }
    }

    static func myKeys(_ s: AccountKeysState) -> MyKeysInfo {
        MyKeysInfo(
            load: load(s.status),
            keys: s.keys.map { settingsKeyRow($0) },
            needsSignIn: s.needsSignIn,
            unavailable: s.unavailable,
            locked: s.locked,
            made: s.made.map { SettingsKeysFreshInfo(id: $0.id, name: $0.label, key: $0.key) },
            busy: s.busy,
            revoked: s.revoked,
            labelMax: Int(s.labelMax),
            error: error(s.error)
        )
    }

    static func settingsApi(_ s: SettingsApiState) -> SettingsApiInfo {
        SettingsApiInfo(
            load: load(s.status),
            allowed: s.allowed,
            baseAddress: s.baseAddress,
            openApiAddress: s.openApiAddress,
            onlyMine: s.onlyMine,
            keys: s.keys.map { settingsKeyRow($0) },
            keysError: error(s.keysError),
            keysNeedPassword: s.keysNeedPassword,
            fresh: settingsKeysFresh(s.fresh),
            making: s.making,
            revokingId: s.revokingId,
            seerr: settingsSeerrCard(s.seerr),
            seerrError: error(s.seerrError),
            seerrGone: s.seerrGone,
            seerrSaving: s.seerrSaving,
            seerrFresh: s.seerrFresh.map { SettingsSeerrFreshInfo(side: $0.side, key: $0.key) },
            notice: settingsKeysNotice(s.notice),
            labelMax: Int(s.labelMax)
        )
    }
}
