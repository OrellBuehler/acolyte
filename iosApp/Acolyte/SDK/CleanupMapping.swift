import Foundation
@preconcurrency import shared

extension Mapping {
    static func cleanupRules(_ s: CleanupRulesState) -> CleanupRulesInfo {
        CleanupRulesInfo(
            load: load(s.status),
            allowed: s.allowed,
            isEmpty: s.isEmpty,
            rows: s.rows.map { cleanupRule($0) },
            watchHistory: s.watchHistory,
            people: s.people.map { CleanupPersonInfo(key: $0.key, name: $0.name, server: $0.server) },
            users: s.users.map { CleanupChoiceInfo(id: $0.id, label: $0.label) },
            folders: s.editorFolders.map { CleanupChoiceInfo(id: $0.id, label: $0.label) },
            editor: s.editor.map { cleanupEditor($0) },
            preview: s.preview.map { cleanupPreview($0) },
            notice: cleanupNotice(s.notice)
        )
    }

    private static func cleanupRule(_ row: CleanupRuleRow) -> CleanupRuleInfo {
        CleanupRuleInfo(
            id: row.id,
            name: row.name,
            kind: row.kind,
            state: CleanupStateID(rawValue: key(row.state)) ?? .preview,
            line: row.line.compactMap { part in
                CleanupLineKindID(rawValue: key(part.kind)).map { CleanupLinePartInfo(kind: $0, count: Int(part.count), name: part.name) }
            },
            canTurnOn: row.canTurnOn,
            busy: row.busy
        )
    }

    private static func cleanupEditor(_ e: CleanupEditor) -> CleanupEditorInfo {
        let d = e.draft
        return CleanupEditorInfo(
            id: e.id,
            isNew: e.isNew,
            name: d.name,
            kind: d.kind,
            folder: d.folder,
            finished: d.finished,
            finishedDays: d.finishedDays.map { Int($0.intValue) },
            people: d.people,
            lastWatched: d.lastWatched.map { Int($0.intValue) },
            addedUnwatched: d.addedUnwatched.map { Int($0.intValue) },
            askedBy: d.askedBy.map { $0.int64Value },
            collection: d.collection,
            grace: d.grace.map { Int($0.intValue) },
            neverAdd: d.neverAdd,
            plexLabel: d.plexLabel,
            saving: e.saving,
            canSave: e.canSave,
            error: error(e.error)
        )
    }

    private static func cleanupPreview(_ p: CleanupPreviewState) -> CleanupPreviewInfo {
        CleanupPreviewInfo(
            name: p.name,
            loading: p.loading,
            error: error(p.error),
            matches: p.matches.map { cleanupMatch($0) },
            skipped: p.skipped.map { cleanupMatch($0) },
            bytes: p.bytes,
            folderTitles: Int(p.folderTitles),
            tooWide: p.tooWide,
            unread: p.unread,
            isEmpty: p.isEmpty
        )
    }

    private static func cleanupMatch(_ m: CleanupMatch) -> CleanupMatchInfo {
        CleanupMatchInfo(titleId: m.titleId, kind: m.kind, name: m.name, year: Int(m.year), bytes: m.bytes, why: m.why, skip: m.skip)
    }

    static func cleanupNotice(_ n: CleanupNotice?) -> CleanupNoticeInfo? {
        guard let n else { return nil }
        return CleanupNoticeInfo(
            seq: Int(n.seq),
            kind: CleanupNoticeKindID(rawValue: key(n.kind)) ?? .failed,
            name: n.name,
            error: error(n.error)
        )
    }

    static func leavingSoon(_ s: LeavingSoonState) -> LeavingSoonInfo {
        LeavingSoonInfo(
            load: load(s.status),
            isEmpty: s.isEmpty,
            rows: s.rows.map { leavingRow($0) },
            canKeep: s.canKeep,
            notice: cleanupNotice(s.notice)
        )
    }

    private static func leavingRow(_ row: LeavingRow) -> LeavingRowInfo {
        let t = row.title
        return LeavingRowInfo(
            id: t.id,
            kind: t.kind,
            name: t.name,
            year: Int(t.year),
            bytes: t.bytes,
            leavesAt: t.leavesAt,
            poster: row.poster,
            daysLeft: Int(row.daysLeft),
            busy: row.busy
        )
    }

    static func titleKeep(_ s: TitleKeepState) -> TitleKeepInfo {
        TitleKeepInfo(
            loaded: s.loaded,
            keep: s.keep,
            leavesAt: s.leavesAt,
            daysLeft: Int(s.daysLeft),
            canKeep: s.canKeep,
            busy: s.busy,
            leaving: s.leaving,
            visible: s.visible,
            notice: cleanupNotice(s.notice)
        )
    }
}
