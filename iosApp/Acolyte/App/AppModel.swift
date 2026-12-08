import Foundation
import Observation

@MainActor
@Observable
final class AppModel {
    private(set) var session: SessionSnapshot = .restoring
    private(set) var live: LiveState = .off
    private(set) var inbox: InboxInfo = .empty
    private(set) var certificate: CertificateDetails?
    private(set) var trustedCertificate: CertificateDetails?

    private let client = SDKClient.shared
    @ObservationIgnored private let inboxDriver = SDKClient.shared.makeInbox()
    @ObservationIgnored private var started = false
    @ObservationIgnored private var lastRefresh = Date()

    func start() async {
        guard !started else { return }
        started = true
        let client = self.client
        await withTaskGroup(of: Void.self) { group in
            group.addTask {
                await client.watchSession { [weak self] value in
                    self?.session = value
                    if case .signedIn = value { self?.refreshInbox() }
                }
            }
            group.addTask {
                await client.watchLive { [weak self] value in
                    self?.live = value
                }
            }
            group.addTask {
                await client.watchCertificate { [weak self] value in
                    self?.certificate = value
                }
            }
            group.addTask {
                await client.watchTrustedCertificate { [weak self] value in
                    self?.trustedCertificate = value
                    Task { await ImageLoader.shared.resetConnections() }
                    FileSaveService.shared.resetConnections()
                }
            }
            group.addTask {
                await client.restore()
                #if DEBUG
                await ScreenshotLaunch.signIn()
                #endif
            }
            let inboxDriver = self.inboxDriver
            group.addTask {
                await inboxDriver.watch { [weak self] value in
                    self?.inbox = value
                }
            }
            group.addTask {
                await inboxDriver.poll()
            }
        }
    }

    func foreground() {
        guard case .signedIn = session, Date().timeIntervalSince(lastRefresh) > 30 else { return }
        lastRefresh = Date()
        let client = self.client
        Task { await client.refresh() }
    }

    func refreshInbox() {
        let inboxDriver = self.inboxDriver
        Task { await inboxDriver.refresh() }
    }

    func trustCertificate(_ sha256: String) {
        let client = self.client
        Task { await client.trustCertificate(sha256: sha256) }
    }

    func dismissCertificate(_ sha256: String) {
        client.dismissCertificate(sha256: sha256)
    }

    func forgetServer() {
        let client = self.client
        Task { await client.forgetServer() }
    }

    func removeCertificateTrust() {
        let client = self.client
        Task { await client.removeCertificateTrust() }
    }

    func signOut() {
        let client = self.client
        Task { await client.signOut() }
    }
}
