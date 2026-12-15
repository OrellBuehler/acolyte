@preconcurrency import shared
import Foundation

enum MissingModeID: String, Hashable, Sendable {
    case off
    case on
    case only
}

struct LibraryMissingInfo: Hashable, Sendable, Identifiable {
    let tmdb: String
    let name: String
    let year: Int
    let poster: String?
    let added: Bool

    var id: String { tmdb }
}

struct LibraryRemoveKeptInfo: Hashable, Sendable, Identifiable {
    let reason: String
    let count: Int

    var id: String { reason }
}

struct LibraryRemoveReviewInfo: Hashable, Sendable {
    let titles: Int
    let deleteFiles: Bool
    let neverAdd: Bool
    let checking: Bool
    let toGo: Int
    let files: Int
    let subtitles: Int
    let bytes: Int64
    let kept: [LibraryRemoveKeptInfo]
    let protectedNames: [String]
    let activeDownloads: Int
    let holdingDays: Int
    let deleteAtOnce: Bool
    let handsOff: Bool
    let failedNames: [String]
    let error: ErrorInfo?
    let running: Bool
    let canConfirm: Bool
    let filesShown: Bool
}

struct LibraryRelinkOptionInfo: Hashable, Sendable, Identifiable {
    let folder: String
    let found: Int

    var id: String { folder }
}

struct LibraryRelinkRowInfo: Hashable, Sendable, Identifiable {
    let key: String
    let name: String
    let label: String
    let folder: String
    let missing: Int
    let options: [LibraryRelinkOptionInfo]
    let chosen: String
    let ticked: Bool

    var id: String { key }
}

struct LibraryRelinkReviewInfo: Hashable, Sendable {
    let checking: Bool
    let rows: [LibraryRelinkRowInfo]
    let fine: Int
    let error: ErrorInfo?
    let running: Bool
    let linkCount: Int
    let canConfirm: Bool
    let isEmpty: Bool
}

extension Mapping {
    static func kotlinMissingMode(_ mode: MissingModeID) -> MissingMode {
        switch mode {
        case .off: MissingMode.off
        case .on: MissingMode.on
        case .only: MissingMode.only
        }
    }

    static func libraryMissing(_ movie: MissingMovie) -> LibraryMissingInfo {
        LibraryMissingInfo(tmdb: movie.tmdb, name: movie.name, year: Int(movie.year), poster: movie.poster, added: movie.added)
    }

    static func libraryRemoveReview(_ review: RemoveReview) -> LibraryRemoveReviewInfo {
        let kept = review.kept.map { LibraryRemoveKeptInfo(reason: $0.reason, count: Int($0.count)) }
        return LibraryRemoveReviewInfo(
            titles: Int(review.titles),
            deleteFiles: review.deleteFiles,
            neverAdd: review.neverAdd,
            checking: review.checking,
            toGo: Int(review.toGo),
            files: Int(review.files),
            subtitles: Int(review.subtitles),
            bytes: review.bytes,
            kept: kept,
            protectedNames: review.protectedNames,
            activeDownloads: Int(review.activeDownloads),
            holdingDays: Int(review.holdingDays),
            deleteAtOnce: review.deleteAtOnce,
            handsOff: review.handsOff,
            failedNames: review.failedNames,
            error: error(review.error),
            running: review.running,
            canConfirm: review.canConfirm,
            filesShown: review.filesShown
        )
    }

    private static func libraryRelinkRow(_ row: RelinkRow) -> LibraryRelinkRowInfo {
        let options = row.options.map { LibraryRelinkOptionInfo(folder: $0.folder, found: Int($0.found)) }
        return LibraryRelinkRowInfo(
            key: row.key,
            name: row.name,
            label: row.label,
            folder: row.folder,
            missing: Int(row.missing),
            options: options,
            chosen: row.chosen,
            ticked: row.ticked
        )
    }

    static func libraryRelinkReview(_ review: RelinkReview) -> LibraryRelinkReviewInfo {
        let rows = review.rows.map { libraryRelinkRow($0) }
        return LibraryRelinkReviewInfo(
            checking: review.checking,
            rows: rows,
            fine: Int(review.fine),
            error: error(review.error),
            running: review.running,
            linkCount: Int(review.linkCount),
            canConfirm: review.canConfirm,
            isEmpty: review.isEmpty
        )
    }
}
