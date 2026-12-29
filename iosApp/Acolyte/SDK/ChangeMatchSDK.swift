@preconcurrency import shared
import Foundation

struct MatchOptionInfo: Identifiable, Hashable, Sendable {
    let key: String
    let name: String
    let label: String
    let poster: String
    let now: Bool
    let inLibrary: Bool
    let canUse: Bool

    var id: String { key }
}

struct ChangeMatchInfo: Hashable, Sendable {
    let kind: String
    let current: String
    let term: String
    let options: [MatchOptionInfo]
    let looking: Bool
    let nothing: Bool
    let using: String
    let error: ErrorInfo?
    let unsupported: Bool
    let done: Bool
    let canLook: Bool
    let idHint: String
}

extension Mapping {
    static func changeMatch(_ s: ChangeMatchState) -> ChangeMatchInfo {
        let options = s.options.map { option in
            MatchOptionInfo(
                key: option.key,
                name: option.name,
                label: option.label,
                poster: option.poster,
                now: option.now,
                inLibrary: option.inLibrary,
                canUse: option.canUse
            )
        }
        return ChangeMatchInfo(
            kind: s.kind,
            current: s.current,
            term: s.term,
            options: options,
            looking: s.looking,
            nothing: s.nothing,
            using: s.using,
            error: error(s.error),
            unsupported: s.unsupported,
            done: s.done,
            canLook: s.canLook,
            idHint: s.idHint
        )
    }
}

final class ChangeMatchDriver: @unchecked Sendable {
    private let presenter: ChangeMatchPresenter

    init(presenter: ChangeMatchPresenter) {
        self.presenter = presenter
    }

    func watch(deliver: @MainActor @Sendable (ChangeMatchInfo) -> Void) async {
        for await state in presenter.state {
            let mapped = Mapping.changeMatch(state)
            await deliver(mapped)
        }
    }

    func setTerm(_ text: String) { presenter.setTerm(text: text) }

    func look() async { try? await presenter.look() }

    func use(_ key: String) async { try? await presenter.use(key: key) }
}
