import Foundation
@preconcurrency import shared

final class CleanupRulesDriver: @unchecked Sendable {
    private let presenter: CleanupRulesPresenter

    init(presenter: CleanupRulesPresenter) {
        self.presenter = presenter
    }

    func watch(deliver: @MainActor @Sendable (CleanupRulesInfo) -> Void) async {
        for await state in presenter.state {
            let mapped = Mapping.cleanupRules(state)
            await deliver(mapped)
        }
    }

    func load() async {
        do { try await presenter.load() } catch {}
    }

    func refresh() async {
        do { try await presenter.refresh() } catch {}
    }

    func openNew() { presenter.openNew() }

    func openEdit(_ id: Int64) { presenter.openEdit(id: id) }

    func closeEditor() { presenter.closeEditor() }

    func setName(_ name: String) { presenter.setName(name: name) }

    func setKind(_ kind: String) { presenter.setKind(kind: kind) }

    func setFolder(_ id: Int64) { presenter.setFolder(id: id) }

    func setFinished(_ on: Bool) { presenter.setFinished(on: on) }

    func setFinishedDays(_ text: String) { presenter.setFinishedDays(text: text) }

    func togglePerson(_ key: String) { presenter.togglePerson(key: key) }

    func setLastWatched(_ text: String) { presenter.setLastWatched(text: text) }

    func setCollection(_ name: String) { presenter.setCollection(name: name) }
    func setAddedUnwatched(_ text: String) { presenter.setAddedUnwatched(text: text) }

    func toggleAsker(_ id: Int64) { presenter.toggleAsker(id: id) }

    func setGrace(_ text: String) { presenter.setGrace(text: text) }

    func setNeverAdd(_ on: Bool) { presenter.setNeverAdd(on: on) }

    func setPlexLabel(_ on: Bool) { presenter.setPlexLabel(on: on) }

    func save() async {
        do { try await presenter.save() } catch {}
    }

    func turnOn(_ id: Int64) async {
        do { try await presenter.turnOn(id: id) } catch {}
    }

    func turnOff(_ id: Int64) async {
        do { try await presenter.turnOff(id: id) } catch {}
    }

    func remove(_ id: Int64) async {
        do { try await presenter.remove(id: id) } catch {}
    }

    func previewRule(_ id: Int64) async {
        do { try await presenter.previewRule(id: id) } catch {}
    }

    func previewDraft() async {
        do { try await presenter.previewDraft() } catch {}
    }

    func closePreview() { presenter.closePreview() }

    func keep(_ titleId: Int64) async {
        do { try await presenter.keep(titleId: titleId) } catch {}
    }

    func dismissNotice(_ seq: Int) { presenter.dismissNotice(seq: Int32(seq)) }
}

final class LeavingSoonDriver: @unchecked Sendable {
    private let presenter: LeavingSoonPresenter

    init(presenter: LeavingSoonPresenter) {
        self.presenter = presenter
    }

    func watch(deliver: @MainActor @Sendable (LeavingSoonInfo) -> Void) async {
        for await state in presenter.state {
            let mapped = Mapping.leavingSoon(state)
            await deliver(mapped)
        }
    }

    func load() async {
        do { try await presenter.load() } catch {}
    }

    func refresh() async {
        do { try await presenter.refresh() } catch {}
    }

    func keep(_ id: Int64) async {
        do { try await presenter.keep(id: id) } catch {}
    }

    func dismissNotice(_ seq: Int) { presenter.dismissNotice(seq: Int32(seq)) }
}

final class TitleKeepDriver: @unchecked Sendable {
    private let presenter: TitleKeepPresenter

    init(presenter: TitleKeepPresenter) {
        self.presenter = presenter
    }

    func watch(deliver: @MainActor @Sendable (TitleKeepInfo) -> Void) async {
        for await state in presenter.state {
            let mapped = Mapping.titleKeep(state)
            await deliver(mapped)
        }
    }

    func load() async {
        do { try await presenter.load() } catch {}
    }

    func refresh() async {
        do { try await presenter.refresh() } catch {}
    }

    func setKeep(_ on: Bool) async {
        do { try await presenter.setKeep(on: on) } catch {}
    }

    func dismissNotice(_ seq: Int) { presenter.dismissNotice(seq: Int32(seq)) }
}
