@preconcurrency import shared
import Foundation

final class RelinkDriver: @unchecked Sendable {
    private let presenter: RelinkPresenter

    init(presenter: RelinkPresenter) {
        self.presenter = presenter
    }

    func watch(deliver: @MainActor @Sendable (RelinkInfo) -> Void) async {
        for await state in presenter.state {
            let mapped = Mapping.relink(state)
            await deliver(mapped)
        }
    }

    func load() async { try? await presenter.load() }

    func setFolder(_ text: String) { presenter.setFolder(text: text) }

    func save() async { try? await presenter.save() }
}
