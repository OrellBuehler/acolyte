import Foundation
import Observation

@MainActor
@Observable
final class TVAppModel {
    private(set) var session: SessionSnapshot = .restoring
    private(set) var certificate: CertificateDetails?
    private(set) var trustedCertificate: CertificateDetails?

    private let client = SDKClient.shared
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
                }
            }
            group.addTask {
                await client.restore()
                #if DEBUG
                await TVScreenshotLaunch.signIn()
                #endif
            }
        }
    }

    func foreground() {
        guard case .signedIn = session, Date().timeIntervalSince(lastRefresh) > 30 else { return }
        lastRefresh = Date()
        let client = self.client
        Task { await client.refresh() }
    }

    func trustCertificate() {
        let client = self.client
        Task { await client.trustCertificate() }
    }

    func dismissCertificate() {
        client.dismissCertificate()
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
