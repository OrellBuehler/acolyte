@preconcurrency import shared
import Foundation

final class SettingsApiDriver: @unchecked Sendable, ReauthHosting {
    private let presenter: SettingsApiPresenter

    let reauth: ReauthDriver

    init(presenter: SettingsApiPresenter) {
        self.presenter = presenter
        reauth = ReauthDriver(gate: presenter.reauth)
    }

    func watch(deliver: @MainActor @Sendable (SettingsApiInfo) -> Void) async {
        for await state in presenter.state {
            let mapped = Mapping.settingsApi(state)
            await deliver(mapped)
        }
    }

    func load() async {
        do { try await presenter.load() } catch {}
    }

    func refresh() async {
        do { try await presenter.refresh() } catch {}
    }

    func reloadSeerr() async {
        do { try await presenter.reloadSeerr() } catch {}
    }

    func makeKey(_ label: String) async {
        do { try await presenter.makeKey(label: label) } catch {}
    }

    func revokeKey(_ id: Int64) async {
        do { try await presenter.revokeKey(id: id) } catch {}
    }

    func dismissFresh() {
        presenter.dismissFresh()
    }

    func setSeerrEnabled(_ on: Bool) async {
        do { try await presenter.setSeerrEnabled(on: on) } catch {}
    }

    func setSeerrDeleteFiles(_ on: Bool) async {
        do { try await presenter.setSeerrDeleteFiles(on: on) } catch {}
    }

    func makeSeerrKey(_ side: String) async {
        do { try await presenter.makeSeerrKey(side: side) } catch {}
    }

    func removeSeerrKey(_ side: String) async {
        do { try await presenter.removeSeerrKey(side: side) } catch {}
    }

    func dismissSeerrFresh() {
        presenter.dismissSeerrFresh()
    }

    func dismissNotice(_ seq: Int) {
        presenter.dismissNotice(seq: Int32(seq))
    }
}
