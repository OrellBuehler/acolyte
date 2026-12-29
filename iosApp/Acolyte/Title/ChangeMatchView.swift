import Observation
import SwiftUI

@MainActor
@Observable
final class ChangeMatchStore {
    private(set) var info: ChangeMatchInfo?
    var term = ""
    let driver: ChangeMatchDriver

    init(driver: ChangeMatchDriver) {
        self.driver = driver
    }

    func watch() async {
        await driver.watch { [weak self] value in
            guard let self else { return }
            if self.info == nil { self.term = value.term }
            self.info = value
        }
    }

    func look() {
        let driver = self.driver
        driver.setTerm(term)
        Task { await driver.look() }
    }

    func use(_ key: String) {
        let driver = self.driver
        Task { await driver.use(key) }
    }
}

struct ChangeMatchView: View {
    @Bindable var store: ChangeMatchStore
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        Group {
            if let info = store.info {
                content(info)
            } else {
                ProgressView()
            }
        }
        .navigationTitle(L10n.tr("match.title"))
        .navigationBarTitleDisplayMode(.inline)
        .task { await store.watch() }
        .task { await store.driver.look() }
    }

    private func content(_ info: ChangeMatchInfo) -> some View {
        Form {
            Section {
                Text(info.current).font(.headline)
                Text(note(info.kind)).font(.callout)
                TextField(L10n.tr("match.search"), text: $store.term)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                    .onSubmit { store.look() }
                Button {
                    store.look()
                } label: {
                    HStack(spacing: Theme.Spacing.small) {
                        if info.looking { ProgressView() }
                        Text(L10n.tr("library.import.lookup.button"))
                    }
                }
                .disabled(info.looking || !info.using.isEmpty)
            }
            problem(info)
            if !info.options.isEmpty {
                Section {
                    ForEach(info.options) { row($0, using: info.using) }
                }
            }
        }
        .onChange(of: info.done) { _, done in
            if done { dismiss() }
        }
    }

    @ViewBuilder
    private func problem(_ info: ChangeMatchInfo) -> some View {
        if info.unsupported {
            Section { Text(L10n.format("common.needs.server", "1.4.14")).foregroundStyle(Theme.failText) }
        } else if let error = info.error {
            Section { Text(LibraryText.error(error)).foregroundStyle(Theme.failText) }
        }
        if info.nothing {
            Section { Text(L10n.format("library.import.lookup.nothing", info.idHint)).foregroundStyle(Theme.textMuted) }
        }
    }

    private func row(_ option: MatchOptionInfo, using: String) -> some View {
        HStack(spacing: Theme.Spacing.medium) {
            LibraryPosterThumb(source: option.poster, name: option.name)
            VStack(alignment: .leading, spacing: 2) {
                Text(option.label).font(.subheadline)
                if option.now {
                    Text(L10n.tr("match.now")).font(.footnote).foregroundStyle(Theme.textMuted)
                } else if option.inLibrary {
                    Text(L10n.tr("library.import.status.in.library")).font(.footnote).foregroundStyle(Theme.textMuted)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if using == option.key {
                ProgressView()
            } else if option.canUse {
                Button(L10n.tr("library.import.lookup.use")) { store.use(option.key) }
                    .buttonStyle(.bordered)
                    .disabled(!using.isEmpty)
            }
        }
    }

    private func note(_ kind: String) -> String {
        switch kind {
        case "show": L10n.tr("match.note.show")
        case "music": L10n.tr("match.note.artist")
        default: L10n.tr("match.note.movie")
        }
    }
}
