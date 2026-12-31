import Foundation

enum CleanupText {
    static func state(_ state: CleanupStateID) -> String {
        switch state {
        case .preview: L10n.tr("cleanup.state.preview")
        case .on: L10n.tr("cleanup.state.on")
        case .off: L10n.tr("cleanup.state.off")
        }
    }

    static func tone(_ state: CleanupStateID) -> ToneKind {
        switch state {
        case .preview: .wait
        case .on: .ok
        case .off: .idle
        }
    }

    static func kind(_ kind: String) -> String {
        kind == "show" ? L10n.tr("cleanup.shows") : L10n.tr("cleanup.movies")
    }

    static func line(_ part: CleanupLinePartInfo) -> String {
        switch part.kind {
        case .finished: L10n.format("cleanup.line.finished", part.count)
        case .lastWatched: L10n.format("cleanup.line.last.watched", part.count)
        case .addedUnwatched: L10n.format("cleanup.line.added.unwatched", part.count)
        case .askedBy: L10n.format("cleanup.line.asked.by", part.count)
        case .inCollection: L10n.format("cleanup.line.in.collection", part.name)
        case .keepNewest: L10n.format("cleanup.line.keep.newest", part.count)
        case .grace: L10n.format("cleanup.line.grace", part.count)
        }
    }

    static func lineText(_ parts: [CleanupLinePartInfo]) -> String {
        parts.map { line($0) }.joined(separator: " · ")
    }

    static func why(_ key: String) -> String {
        switch key {
        case "finished_by": L10n.tr("cleanup.why.finished.by")
        case "last_watched": L10n.tr("cleanup.why.last.watched")
        case "added_unwatched": L10n.tr("cleanup.why.added.unwatched")
        case "asked_by": L10n.tr("cleanup.why.asked.by")
        case "in_collection": L10n.tr("cleanup.why.in.collection")
        case "keep_newest": L10n.tr("cleanup.why.keep.newest")
        default: key
        }
    }

    static func skip(_ key: String) -> String {
        switch key {
        case "keep": L10n.tr("cleanup.skip.keep")
        case "protected": L10n.tr("cleanup.skip.protected")
        case "downloading": L10n.tr("cleanup.skip.downloading")
        case "asked_not_available": L10n.tr("cleanup.skip.asked.not.available")
        case "added_today": L10n.tr("cleanup.skip.added.today")
        case "hands_off": L10n.tr("cleanup.skip.hands.off")
        case "file_kept": L10n.tr("cleanup.skip.file.kept")
        case "shared_file": L10n.tr("cleanup.skip.shared.file")
        case "other_folder": L10n.tr("cleanup.skip.other.folder")
        default: key
        }
    }

    static func bytes(_ value: Int64) -> String {
        LibraryText.bytes(value)
    }

    static func date(_ iso: String) -> String {
        guard let date = Format.date(iso: iso) else { return "" }
        return date.formatted(date: .abbreviated, time: .omitted)
    }

    static func leavesOn(_ iso: String) -> String {
        let day = date(iso)
        return day.isEmpty ? "" : L10n.format("cleanup.leaves.on", day)
    }

    static func leaving(leavesAt: String, daysLeft: Int) -> String {
        [leavesOn(leavesAt), L10n.format("cleanup.days.left", daysLeft)].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    static func titleName(_ name: String, year: Int) -> String {
        year > 0 ? "\(name) (\(year))" : name
    }

    static func previewLine(_ preview: CleanupPreviewInfo) -> String {
        L10n.format("cleanup.preview.line", preview.matches.count, preview.folderTitles, bytes(preview.bytes))
    }

    static func notice(_ notice: CleanupNoticeInfo) -> String {
        switch notice.kind {
        case .saved: L10n.tr("cleanup.saved")
        case .turnedOn: L10n.format("cleanup.turned.on", notice.name)
        case .turnedOff: L10n.format("cleanup.turned.off", notice.name)
        case .removed: L10n.tr("cleanup.removed")
        case .kept: L10n.tr("cleanup.kept")
        case .unkept: L10n.tr("cleanup.unkept")
        case .needsPreview: L10n.tr("cleanup.needs.preview")
        case .failed: failed(notice)
        }
    }

    private static func failed(_ notice: CleanupNoticeInfo) -> String {
        let base = L10n.tr("cleanup.failed")
        guard let error = notice.error else { return base }
        return base + "\n" + LibraryText.error(error)
    }
}
