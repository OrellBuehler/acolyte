@preconcurrency import shared
import Foundation

struct DiskRowInfo: Hashable, Sendable, Identifiable {
    let fileId: Int64
    let title: String
    let path: String

    var id: Int64 { fileId }
}

struct DiskTitleInfo: Hashable, Sendable, Identifiable {
    let id: Int64
    let name: String
    let files: Int
}

enum DiskNoticeKindID: String, Hashable, Sendable {
    case markedMissing = "markedmissing"
    case markedFound = "markedfound"
    case lookingAgain = "lookingagain"
    case removed
    case failed
}

struct DiskNoticeInfo: Hashable, Sendable {
    let seq: Int
    let kind: DiskNoticeKindID
    let count: Int
    let skipped: Int
    let notRemoved: [String]
    let error: ErrorInfo?
}

struct DiskCheckInfo: Hashable, Sendable {
    let load: LoadInfo
    let unreadable: Bool
    let empty: Bool
    let mostlyGone: Bool
    let checked: Int
    let unread: Int
    let gone: [DiskRowInfo]
    let back: [DiskRowInfo]
    let stillMissing: [DiskRowInfo]
    let stillMissingMore: Int
    let stillLeft: Int
    let asksMounted: Bool
    let stillBlocked: Bool
    let titles: [DiskTitleInfo]
    let noFiles: Int
    let picked: Set<Int64>
    let busy: Bool
    let notice: DiskNoticeInfo?
    let loaded: Bool
    let atRisk: Bool
    let mountedConfirmed: Bool
    let isClean: Bool
    let goneMore: Int
    let backMore: Int
    let titlesMore: Int

    static let initial = DiskCheckInfo(
        load: .loading,
        unreadable: false,
        empty: false,
        mostlyGone: false,
        checked: 0,
        unread: 0,
        gone: [],
        back: [],
        stillMissing: [],
        stillMissingMore: 0,
        stillLeft: 0,
        asksMounted: false,
        stillBlocked: false,
        titles: [],
        noFiles: 0,
        picked: [],
        busy: false,
        notice: nil,
        loaded: false,
        atRisk: false,
        mountedConfirmed: false,
        isClean: false,
        goneMore: 0,
        backMore: 0,
        titlesMore: 0
    )
}

extension Mapping {
    private static func diskRow(_ row: DiskRow) -> DiskRowInfo {
        DiskRowInfo(fileId: row.fileId, title: row.title, path: row.path)
    }

    private static func diskNotice(_ notice: DiskNotice?) -> DiskNoticeInfo? {
        guard let notice else { return nil }
        return DiskNoticeInfo(
            seq: Int(notice.seq),
            kind: DiskNoticeKindID(rawValue: key(notice.kind)) ?? .failed,
            count: Int(notice.count),
            skipped: Int(notice.skipped),
            notRemoved: notice.notRemoved,
            error: error(notice.error)
        )
    }

    static func diskCheck(_ s: DiskCheckState) -> DiskCheckInfo {
        let gone = s.gone.map { diskRow($0) }
        let back = s.back.map { diskRow($0) }
        let stillMissing = s.stillMissing.map { diskRow($0) }
        let titles = s.titles.map { DiskTitleInfo(id: $0.id, name: $0.name, files: Int($0.files)) }
        let picked = Set(s.picked.map { $0.int64Value })
        return DiskCheckInfo(
            load: load(s.status),
            unreadable: s.unreadable,
            empty: s.empty,
            mostlyGone: s.mostlyGone,
            checked: Int(s.checked),
            unread: Int(s.unread),
            gone: gone,
            back: back,
            stillMissing: stillMissing,
            stillMissingMore: Int(s.stillMissingMore),
            stillLeft: Int(s.stillLeft),
            asksMounted: s.asksMounted,
            stillBlocked: s.stillBlocked,
            titles: titles,
            noFiles: Int(s.noFiles),
            picked: picked,
            busy: s.busy,
            notice: diskNotice(s.notice),
            loaded: s.loaded,
            atRisk: s.atRisk,
            mountedConfirmed: s.mountedConfirmed,
            isClean: s.isClean,
            goneMore: Int(s.goneMore),
            backMore: Int(s.backMore),
            titlesMore: Int(s.titlesMore)
        )
    }
}

final class LibraryDiskCheckDriver: @unchecked Sendable {
    private let presenter: LibraryDiskCheckPresenter

    init(presenter: LibraryDiskCheckPresenter) {
        self.presenter = presenter
    }

    func watch(deliver: @MainActor @Sendable (DiskCheckInfo) -> Void) async {
        for await state in presenter.state {
            let mapped = Mapping.diskCheck(state)
            await deliver(mapped)
        }
    }

    func load() async {
        do {
            try await presenter.load()
        } catch {}
    }

    func refresh() async {
        do {
            try await presenter.refresh()
        } catch {}
    }

    func markMissing() async {
        do {
            try await presenter.markMissing()
        } catch {}
    }

    func markFound() async {
        do {
            try await presenter.markFound()
        } catch {}
    }

    func lookAgain() async {
        do {
            try await presenter.lookAgain()
        } catch {}
    }

    func removePicked() async {
        do {
            try await presenter.removePicked()
        } catch {}
    }

    func toggleTitle(_ id: Int64) {
        presenter.toggleTitle(id: id)
    }

    func confirmMounted(_ confirmed: Bool) {
        presenter.confirmMounted(confirmed: confirmed)
    }

    func pickAllTitles() {
        presenter.pickAllTitles()
    }

    func dismissNotice(_ seq: Int) {
        presenter.dismissNotice(seq: Int32(seq))
    }
}
