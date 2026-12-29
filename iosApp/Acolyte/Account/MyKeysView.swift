import SwiftUI

struct MyKeysView: View {
    @State private var store = MyKeysStore()
    @State private var label = ""
    @State private var scope: MyKeyScopeKind = .readWrite
    @State private var revoking: SettingsKeysRowInfo?
    @State private var sharing: SettingsKeysShareItem?

    private var info: MyKeysInfo { store.info }

    var body: some View {
        StatusContent(load: info.load, isEmpty: false, reload: { await store.refresh() }) {
            EmptyView()
        } content: {
            Form {
                if let error = info.error {
                    Section { NoticeBanner(text: error.localized) }
                }
                Section {
                    content
                } footer: {
                    Text(L10n.tr("myaccount.keys.about"))
                }
            }
            .refreshable { await store.refresh() }
        }
        .navigationTitle(L10n.tr("myaccount.keys"))
        .noticeToast(store.notices)
        .reauthSheet(store.reauth)
        .confirmationDialog(
            revoking.map { L10n.format("settings.keys.api.revoke.title", $0.label) } ?? "",
            isPresented: Binding(get: { revoking != nil }, set: { if !$0 { revoking = nil } }),
            titleVisibility: .visible,
            presenting: revoking
        ) { key in
            Button(L10n.tr("settings.keys.revoke"), role: .destructive) { store.revoke(key.id) }
            Button(L10n.tr("settings.keys.keep"), role: .cancel) {}
        } message: { _ in
            Text(L10n.tr("settings.keys.api.revoke.text"))
        }
        .sheet(item: $sharing) { item in
            ActivityShareSheet(items: [item.text])
        }
        .onChange(of: info.made?.id) { _, id in
            if id != nil { label = "" }
        }
        .task { await store.watch() }
        .task { await store.load() }
    }

    @ViewBuilder
    private var content: some View {
        if info.needsSignIn {
            Text(L10n.tr("myaccount.keys.sign.in"))
                .foregroundStyle(Theme.textMuted)
        } else if info.unavailable {
            Text(L10n.tr("myaccount.keys.unavailable"))
                .foregroundStyle(Theme.textMuted)
        } else if info.locked {
            Text(L10n.tr("myaccount.keys.locked"))
                .foregroundStyle(Theme.textMuted)
            Button(L10n.tr("myaccount.keys.unlock")) { store.unlock() }
        } else {
            if let made = info.made {
                SettingsKeysFreshBox(
                    title: made.name,
                    text: L10n.tr("settings.keys.api.fresh.text"),
                    secret: made.key,
                    copy: {
                        settingsKeysCopy(made.key)
                        store.notices.show(L10n.tr("settings.keys.copied.key"))
                    },
                    share: { sharing = SettingsKeysShareItem(text: made.key) },
                    close: { store.dismissMade() }
                )
            }
            form
            rows
        }
    }

    @ViewBuilder
    private var form: some View {
        TextField(L10n.tr("settings.keys.key.name"), text: $label, prompt: Text(L10n.tr("settings.keys.api.name.hint")))
            .onChange(of: label) { _, value in
                if value.count > info.labelMax { label = String(value.prefix(info.labelMax)) }
            }
        Picker(L10n.tr("myaccount.keys.scope"), selection: $scope) {
            ForEach(MyKeyScopeKind.allCases) { value in
                Text(scopeText(value)).tag(value)
            }
        }
        Button(L10n.tr("settings.keys.api.make")) { store.make(label, scope) }
            .disabled(label.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || info.busy)
    }

    @ViewBuilder
    private var rows: some View {
        if info.keys.isEmpty {
            Text(L10n.tr("settings.keys.api.none"))
                .foregroundStyle(Theme.textMuted)
        } else {
            ForEach(info.keys) { key in
                SettingsKeysRowView(
                    label: key.label,
                    hint: key.hint,
                    lines: [SettingsKeysText.usage(key.createdAt, key.lastUsedAt)]
                ) {
                    Button(L10n.tr("settings.keys.revoke"), role: .destructive) { revoking = key }
                        .buttonStyle(.borderless)
                        .disabled(info.busy)
                }
            }
        }
    }

    private func scopeText(_ scope: MyKeyScopeKind) -> String {
        switch scope {
        case .readWrite: L10n.tr("myaccount.keys.scope.read.write")
        case .read: L10n.tr("myaccount.keys.scope.read")
        case .all: L10n.tr("myaccount.keys.scope.all")
        }
    }
}
