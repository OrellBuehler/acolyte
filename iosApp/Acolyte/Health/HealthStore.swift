import Foundation
import Observation

@MainActor
@Observable
final class HealthStore {
    private(set) var info: HealthInfo = .initial

    let reauth: ReauthStore

    private let driver: HealthDriver

    init() {
        let driver = SDKClient.shared.makeHealth()
        self.driver = driver
        reauth = ReauthStore(driver: driver.reauth)
    }

    func watch() async {
        await driver.watch { [weak self] value in
            self?.info = value
        }
    }

    func load() async {
        await driver.load()
    }

    func followLive() async {
        await driver.followLive()
    }

    func refresh() async {
        await driver.refresh()
    }

    func checkAll() {
        let driver = self.driver
        Task { await driver.checkAll() }
    }

    func check(_ key: String) {
        let driver = self.driver
        Task { await driver.check(key) }
    }

    func markCopies(_ key: String) {
        let driver = self.driver
        Task { await driver.markCopies(key) }
    }

    func undoCopies(_ folder: Int64) {
        let driver = self.driver
        Task { await driver.undoCopies(folder) }
    }

    func checkUpdates() {
        let driver = self.driver
        Task { await driver.checkUpdates() }
    }

    func setCheckOn(_ on: Bool) {
        let driver = self.driver
        Task { await driver.setCheckOn(on) }
    }

    func setMode(_ mode: StatusModeID) {
        let driver = self.driver
        Task { await driver.setMode(mode) }
    }

    func askInstall() {
        driver.askInstall()
    }

    func closePrompt() {
        driver.closePrompt()
    }

    func acceptPrompt() {
        let driver = self.driver
        Task { await driver.acceptPrompt() }
    }

    func goBack() {
        let driver = self.driver
        Task { await driver.goBack() }
    }

    func downloadBundle() {
        let driver = self.driver
        Task { await driver.downloadBundle() }
    }

    func bundleHandled() {
        driver.bundleHandled()
    }

    func dismissNotice() {
        driver.dismissNotice()
    }
}
