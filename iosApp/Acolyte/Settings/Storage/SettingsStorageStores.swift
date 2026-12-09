import Foundation
import Observation

@MainActor
@Observable
final class SettingsStorageStore {
    private(set) var info: SettingsStorageInfo = .initial
    let toaster = SettingsControlsToaster()

    @ObservationIgnored private var lastNotice = 0

    private let driver = SDKClient.shared.makeSettingsStorage()

    func watch() async {
        await driver.watch { [weak self] value in
            self?.take(value)
        }
    }

    private func take(_ value: SettingsStorageInfo) {
        info = value
        guard let notice = value.notice, notice.id != lastNotice else { return }
        lastNotice = notice.id
        toaster.show(SettingsStorageText.notice(notice))
        driver.dismissNotice()
    }

    func load() async { await driver.load() }

    func refresh() async { await driver.refresh() }

    func setRange(_ part: StoragePartID, _ days: Int) { driver.setRange(part, days) }

    func setLimit(_ limit: StorageLimitID, _ value: Int) {
        let driver = self.driver
        Task { await driver.setLimit(limit, value) }
    }

    func clear(_ part: StoragePartID) {
        let driver = self.driver
        Task { await driver.clear(part) }
    }

    func shrink() {
        let driver = self.driver
        Task { await driver.shrink() }
    }
}

@MainActor
@Observable
final class SettingsStorageGroupsStore {
    private(set) var info: SettingsStorageGroupsInfo = .initial
    let toaster = SettingsControlsToaster()

    @ObservationIgnored private var lastSaved = 0
    @ObservationIgnored private var errorShown = false

    private let driver = SDKClient.shared.makeSettingsStorageGroups()

    func watch() async {
        await driver.watch { [weak self] value in
            self?.take(value)
        }
    }

    private func take(_ value: SettingsStorageGroupsInfo) {
        info = value
        if value.savedCount > lastSaved {
            lastSaved = value.savedCount
            toaster.show(L10n.tr("settings.storage.groups.saved"))
        }
        guard let error = value.error else {
            errorShown = false
            return
        }
        guard !errorShown else { return }
        errorShown = true
        toaster.show(SettingsServerWords.withError(L10n.tr("settings.storage.groups.save.failed"), error))
        driver.dismissError()
    }

    func load() async { await driver.load() }

    func refresh() async { await driver.refresh() }

    func setOn(_ on: Bool) {
        let driver = self.driver
        Task { await driver.setOn(on) }
    }

    func move(_ id: Int64, _ by: Int) {
        let driver = self.driver
        Task { await driver.move(id, by) }
    }

    func setEnabled(_ id: Int64, _ enabled: Bool) {
        let driver = self.driver
        Task { await driver.setEnabled(id, enabled) }
    }

    func remove(_ id: Int64) {
        let driver = self.driver
        Task { await driver.remove(id) }
    }

    func openNew() { driver.openNew() }

    func openEdit(_ id: Int64) { driver.openEdit(id) }

    func closeEditor() { driver.closeEditor() }

    func setName(_ text: String) { driver.setName(text) }

    func setStrategy(_ strategy: StorageStrategyID) { driver.setStrategy(strategy) }

    func setMinFree(_ text: String) { driver.setMinFree(text) }

    func setGroupEnabled(_ on: Bool) { driver.setGroupEnabled(on) }

    func toggleFolder(_ id: Int64, _ on: Bool) { driver.toggleFolder(id, on) }

    func moveFolder(_ id: Int64, _ by: Int) { driver.moveFolder(id, by) }

    func save() {
        let driver = self.driver
        Task { await driver.save() }
    }
}
