import Foundation
import Observation

@MainActor
@Observable
final class SettingsApiStore {
    private(set) var info: SettingsApiInfo = .initial

    let reauth: ReauthStore

    private let driver: SettingsApiDriver

    init() {
        let driver = SDKClient.shared.makeSettingsApi()
        self.driver = driver
        reauth = ReauthStore(driver: driver.reauth)
    }

    func watch() async {
        await driver.watch { [weak self] value in
            self?.info = value
        }
    }

    func load() async { await driver.load() }

    func refresh() async { await driver.refresh() }

    func reloadSeerr() {
        let driver = self.driver
        Task { await driver.reloadSeerr() }
    }

    func makeKey(_ label: String) {
        let driver = self.driver
        Task { await driver.makeKey(label) }
    }

    func revokeKey(_ id: Int64) {
        let driver = self.driver
        Task { await driver.revokeKey(id) }
    }

    func dismissFresh() { driver.dismissFresh() }

    func setSeerrEnabled(_ on: Bool) {
        let driver = self.driver
        Task { await driver.setSeerrEnabled(on) }
    }

    func setSeerrDeleteFiles(_ on: Bool) {
        let driver = self.driver
        Task { await driver.setSeerrDeleteFiles(on) }
    }

    func makeSeerrKey(_ side: String) {
        let driver = self.driver
        Task { await driver.makeSeerrKey(side) }
    }

    func removeSeerrKey(_ side: String) {
        let driver = self.driver
        Task { await driver.removeSeerrKey(side) }
    }

    func dismissSeerrFresh() { driver.dismissSeerrFresh() }

    func dismissNotice(_ seq: Int) { driver.dismissNotice(seq) }
}
