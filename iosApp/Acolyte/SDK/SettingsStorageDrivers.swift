@preconcurrency import shared
import Foundation

final class SettingsStorageDriver: @unchecked Sendable {
    private let presenter: SettingsStoragePresenter

    init(presenter: SettingsStoragePresenter) {
        self.presenter = presenter
    }

    func watch(deliver: @MainActor @Sendable (SettingsStorageInfo) -> Void) async {
        for await state in presenter.state {
            let mapped = Mapping.settingsStorage(state)
            await deliver(mapped)
        }
    }

    func load() async {
        do { try await presenter.load() } catch {}
    }

    func refresh() async {
        do { try await presenter.refresh() } catch {}
    }

    func setRange(_ part: StoragePartID, _ days: Int) {
        presenter.setRange(part: Mapping.kotlinStoragePart(part), days: Int32(days))
    }

    func setLimit(_ limit: StorageLimitID, _ value: Int) async {
        do { try await presenter.setLimit(limit: Mapping.kotlinStorageLimit(limit), value: Int32(value)) } catch {}
    }

    func clear(_ part: StoragePartID) async {
        do { try await presenter.clear(part: Mapping.kotlinStoragePart(part)) } catch {}
    }

    func shrink() async {
        do { try await presenter.shrink() } catch {}
    }

    func dismissNotice() {
        presenter.dismissNotice()
    }
}

final class SettingsStorageGroupsDriver: @unchecked Sendable {
    private let presenter: SettingsStorageGroupsPresenter

    init(presenter: SettingsStorageGroupsPresenter) {
        self.presenter = presenter
    }

    func watch(deliver: @MainActor @Sendable (SettingsStorageGroupsInfo) -> Void) async {
        for await state in presenter.state {
            let mapped = Mapping.settingsStorageGroups(state)
            await deliver(mapped)
        }
    }

    func load() async {
        do { try await presenter.load() } catch {}
    }

    func refresh() async {
        do { try await presenter.refresh() } catch {}
    }

    func setOn(_ on: Bool) async {
        do { try await presenter.setOn(on: on) } catch {}
    }

    func move(_ id: Int64, _ by: Int) async {
        do { try await presenter.move(id: id, by: Int32(by)) } catch {}
    }

    func setEnabled(_ id: Int64, _ enabled: Bool) async {
        do { try await presenter.setEnabled(id: id, enabled: enabled) } catch {}
    }

    func remove(_ id: Int64) async {
        do { try await presenter.remove(id: id) } catch {}
    }

    func openNew() {
        presenter.openNew()
    }

    func openEdit(_ id: Int64) {
        presenter.openEdit(id: id)
    }

    func closeEditor() {
        presenter.closeEditor()
    }

    func setName(_ text: String) {
        presenter.setName(text: text)
    }

    func setStrategy(_ strategy: StorageStrategyID) {
        presenter.setStrategy(strategy: Mapping.kotlinStorageStrategy(strategy))
    }

    func setMinFree(_ text: String) {
        presenter.setMinFree(text: text)
    }

    func setGroupEnabled(_ on: Bool) {
        presenter.setGroupEnabled(on: on)
    }

    func toggleFolder(_ id: Int64, _ on: Bool) {
        presenter.toggleFolder(id: id, on: on)
    }

    func moveFolder(_ id: Int64, _ by: Int) {
        presenter.moveFolder(id: id, by: Int32(by))
    }

    func save() async {
        do { try await presenter.save() } catch {}
    }

    func dismissError() {
        presenter.dismissError()
    }
}
