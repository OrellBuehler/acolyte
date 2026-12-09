import SwiftUI

struct AddShowRefView: View {
    @State private var store: AddTitleStore
    @State private var title = TitleStore(kind: "show", tmdb: "", libraryId: 0, openLibrary: false)
    @Environment(\.dismiss) private var dismiss

    init(ref: String, source: String, name: String) {
        _store = State(initialValue: AddTitleStore(driver: SDKClient.shared.makeAddShowRef(ref: ref, source: source, name: name)))
    }

    var body: some View {
        NavigationStack {
            AddTitleView(store: store, title: title)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button(L10n.tr("title.close")) { dismiss() }
                    }
                }
        }
        .presentationDragIndicator(.visible)
        .onChange(of: store.info?.addedId ?? 0) { _, added in
            if added > 0 { dismiss() }
        }
    }
}

@MainActor
@Observable
final class AskShowRefStore {
    private(set) var info: AskSheetInfo = .initial

    @ObservationIgnored private let driver: AskDriver

    init(ref: String, source: String) {
        driver = SDKClient.shared.makeAskShowRef(ref: ref, source: source)
    }

    func watch() async {
        await driver.watch { [weak self] value in
            self?.info = value
        }
    }

    func load() async { await driver.load() }

    func select(_ key: String) { driver.select(key) }

    func toggleAlso(_ key: String) { driver.toggleAlso(key) }

    func setFollow(_ on: Bool) { driver.setFollow(on) }

    func setMode(_ mode: ShowModeKind) { driver.setMode(mode) }

    func submit() {
        let driver = self.driver
        Task { await driver.submit() }
    }
}

struct AskShowRefView: View {
    @State private var store: AskShowRefStore
    @Environment(\.dismiss) private var dismiss

    init(ref: String, source: String) {
        _store = State(initialValue: AskShowRefStore(ref: ref, source: source))
    }

    private var info: AskSheetInfo { store.info }

    var body: some View {
        NavigationStack {
            Group {
                if let outcome = info.outcome {
                    AskDoneView(
                        title: RequestsWords.outcomeTitle(outcome, doneName, fourK: info.outcomeFourK),
                        message: RequestsWords.outcomeMessage(outcome)
                    ) { dismiss() }
                } else {
                    switch info.load.phase {
                    case .loading: LoadingStateView()
                    case .failed: ErrorStateView(error: info.load.error ?? .unknown) { Task { await store.load() } }
                    case .ready: form
                    }
                }
            }
            .navigationTitle(L10n.format("requests.ask.title", RequestsWords.titleWithYear(info.name, info.year)))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("common.cancel")) { dismiss() }
                }
                if info.outcome == nil, info.load.phase == .ready {
                    ToolbarItem(placement: .confirmationAction) {
                        if info.busy {
                            ProgressView()
                        } else {
                            Button(submitLabel) { store.submit() }
                                .disabled(!info.canSubmit)
                        }
                    }
                }
            }
        }
        .task { await store.watch() }
        .task { await store.load() }
    }

    private var doneName: String {
        guard info.mode == .future else { return info.name }
        let words = L10n.tr("requests.seasons.future")
        return "\(info.name) (\(words))"
    }

    private var submitLabel: String {
        info.mode == .future ? L10n.tr("requests.ask.future") : L10n.tr("requests.ask.all.seasons")
    }

    private var hint: String {
        if let brief = info.brief {
            return L10n.format("requests.ask.already.show", RequestsWords.seasons(brief.seasons), brief.stateLabel)
        }
        return L10n.tr("requests.ask.hear")
    }

    private var form: some View {
        Form {
            Section {
                Text(hint)
                    .font(.callout)
                    .foregroundStyle(Theme.textMuted)
                if info.neverAdd {
                    Text(L10n.tr("requests.error.never.add")).foregroundStyle(Theme.failText)
                }
            }
            Section(L10n.tr("requests.ask.what")) {
                ChoiceRow(title: L10n.tr("requests.mode.all"), hint: L10n.tr("requests.mode.all.hint"), selected: info.mode == .all) {
                    store.setMode(.all)
                }
                ChoiceRow(
                    title: L10n.tr("requests.mode.future"),
                    hint: L10n.tr("requests.mode.future.hint"),
                    selected: info.mode == .future
                ) { store.setMode(.future) }
            }
            if info.showsQuality {
                Section(L10n.tr("requests.quality")) {
                    ForEach(info.pills) { pill in
                        Button {
                            store.select(pill.key)
                        } label: {
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(RequestsWords.quality(pill.line, pill.name))
                                        .foregroundStyle(pill.disabled ? Theme.textMuted : Theme.text)
                                    if pill.note != .plain {
                                        Text(L10n.tr(pill.note == .inLibrary ? "requests.pill.in.library" : "requests.pill.requested"))
                                            .font(.footnote)
                                            .foregroundStyle(Theme.textMuted)
                                    }
                                }
                                Spacer()
                                if pill.key == info.selected {
                                    Image(systemName: "checkmark").foregroundStyle(Theme.accentText)
                                }
                            }
                        }
                        .disabled(pill.disabled)
                    }
                    ForEach(info.alsoPills) { pill in
                        Toggle(
                            L10n.format("requests.also.ask", RequestsWords.quality(pill.line, pill.name)),
                            isOn: Binding(get: { info.also.contains(pill.key) }, set: { _ in store.toggleAlso(pill.key) })
                        )
                    }
                }
            }
            Section {
                Toggle(isOn: Binding(get: { info.follow }, set: { store.setFollow($0) })) {
                    VStack(alignment: .leading) {
                        Text(L10n.tr("requests.follow"))
                        Text(L10n.tr("requests.follow.hint")).font(.footnote).foregroundStyle(Theme.textMuted)
                    }
                }
            } footer: {
                if let error = info.error {
                    Text(RequestsWords.error(error)).foregroundStyle(Theme.failText)
                }
            }
        }
    }
}
