import SwiftUI

struct SettingsMediaServersOwnedSheet: View {
    let store: SettingsMediaServersStore

    private var owned: SettingsMediaServersOwnedInfo? { store.info.owned }

    var body: some View {
        NavigationStack {
            Form {
                if let owned {
                    Section {
                        Text(L10n.tr("settings.mediaservers.owned.hint"))
                            .font(.footnote)
                            .foregroundStyle(Theme.textMuted)
                    }
                    content(owned)
                }
            }
            .navigationTitle(L10n.tr("settings.mediaservers.owned.title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("common.cancel")) { store.closeOwned() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    if owned?.saving == true {
                        ProgressView()
                    } else {
                        Button(L10n.tr("settings.mediaservers.save")) { store.saveOwned() }
                            .disabled(owned?.canSave != true)
                    }
                }
            }
        }
        .interactiveDismissDisabled(owned?.saving == true)
        .reauthSheet(store.reauth)
    }

    @ViewBuilder
    private func content(_ owned: SettingsMediaServersOwnedInfo) -> some View {
        if owned.loading {
            Section { ProgressView().frame(maxWidth: .infinity) }
        } else if let error = owned.error {
            Section {
                Text(error.localized).font(.footnote).foregroundStyle(Theme.failText)
                if !owned.detail.isEmpty {
                    Text(owned.detail).font(.footnote).foregroundStyle(Theme.failText)
                }
            }
        } else if owned.libraries.isEmpty {
            Section {
                Text(L10n.tr("settings.mediaservers.owned.none")).foregroundStyle(Theme.textMuted)
            }
        } else {
            Section {
                ForEach(owned.libraries) { library in
                    Toggle(library.title, isOn: Binding(get: { library.on }, set: { store.setOwnedLibrary(library.key, $0) }))
                }
            } footer: {
                Text(SettingsMediaServersWords.ownedSummary(owned))
            }
            if let saveError = owned.saveError {
                Section {
                    Text(saveError.localized).font(.footnote).foregroundStyle(Theme.failText)
                    if !owned.detail.isEmpty {
                        Text(owned.detail).font(.footnote).foregroundStyle(Theme.failText)
                    }
                }
            }
        }
    }
}
