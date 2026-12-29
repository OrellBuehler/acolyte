import Foundation
import Observation

@MainActor
@Observable
final class CleanupRulesStore {
    private(set) var info: CleanupRulesInfo = .initial
    private(set) var previewRuleId: Int64?

    private let driver = SDKClient.shared.makeCleanupRules()

    func watch() async {
        await driver.watch { [weak self] value in
            self?.info = value
        }
    }

    func load() async { await driver.load() }

    func refresh() async { await driver.refresh() }

    func openNew() { driver.openNew() }

    func openEdit(_ id: Int64) { driver.openEdit(id) }

    func closeEditor() { driver.closeEditor() }

    func setName(_ name: String) { driver.setName(name) }

    func setKind(_ kind: String) { driver.setKind(kind) }

    func setFolder(_ id: Int64) { driver.setFolder(id) }

    func setFinished(_ on: Bool) { driver.setFinished(on) }

    func setFinishedDays(_ text: String) { driver.setFinishedDays(text) }

    func togglePerson(_ key: String) { driver.togglePerson(key) }

    func setLastWatched(_ text: String) { driver.setLastWatched(text) }

    func setCollection(_ name: String) { driver.setCollection(name) }
    func setAddedUnwatched(_ text: String) { driver.setAddedUnwatched(text) }

    func toggleAsker(_ id: Int64) { driver.toggleAsker(id) }

    func setGrace(_ text: String) { driver.setGrace(text) }

    func setNeverAdd(_ on: Bool) { driver.setNeverAdd(on) }

    func setPlexLabel(_ on: Bool) { driver.setPlexLabel(on) }

    func save() {
        let driver = self.driver
        Task { await driver.save() }
    }

    func turnOn(_ id: Int64) {
        let driver = self.driver
        Task { await driver.turnOn(id) }
    }

    func turnOff(_ id: Int64) {
        let driver = self.driver
        Task { await driver.turnOff(id) }
    }

    func remove(_ id: Int64) {
        let driver = self.driver
        Task { await driver.remove(id) }
    }

    func previewRule(_ id: Int64) {
        previewRuleId = id
        let driver = self.driver
        Task { await driver.previewRule(id) }
    }

    func previewDraft() {
        previewRuleId = nil
        let driver = self.driver
        Task { await driver.previewDraft() }
    }

    func closePreview() {
        previewRuleId = nil
        driver.closePreview()
    }

    func keep(_ titleId: Int64) {
        let driver = self.driver
        Task { await driver.keep(titleId) }
    }

    func dismissNotice(_ seq: Int) { driver.dismissNotice(seq) }
}

@MainActor
@Observable
final class LeavingSoonStore {
    private(set) var info: LeavingSoonInfo = .initial

    private let driver = SDKClient.shared.makeLeavingSoon()

    func watch() async {
        await driver.watch { [weak self] value in
            self?.info = value
        }
    }

    func load() async { await driver.load() }

    func refresh() async { await driver.refresh() }

    func keep(_ id: Int64) {
        let driver = self.driver
        Task { await driver.keep(id) }
    }

    func dismissNotice(_ seq: Int) { driver.dismissNotice(seq) }
}

@MainActor
@Observable
final class TitleKeepStore {
    private(set) var info: TitleKeepInfo = .initial

    private let driver: TitleKeepDriver

    init(titleId: Int64) {
        driver = SDKClient.shared.makeTitleKeep(titleId: titleId)
    }

    func watch() async {
        await driver.watch { [weak self] value in
            self?.info = value
        }
    }

    func load() async { await driver.load() }

    func refresh() async { await driver.refresh() }

    func setKeep(_ on: Bool) {
        let driver = self.driver
        Task { await driver.setKeep(on) }
    }

    func dismissNotice(_ seq: Int) { driver.dismissNotice(seq) }
}
