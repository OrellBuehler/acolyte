import SwiftUI

struct SettingsStorageGroupsView: View {
    @State private var store = SettingsStorageGroupsStore()
    @State private var removing: StorageGroupRowInfo?

    private var info: SettingsStorageGroupsInfo { store.info }

    var body: some View {
        Group {
            if !info.allowed {
                NotAllowedView()
            } else {
                StatusContent(load: info.load, isEmpty: false, reload: { await store.refresh() }) {
                    EmptyView()
                } content: {
                    list
                }
            }
        }
        .navigationTitle(L10n.tr("settings.storage.groups.title"))
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                if info.on && info.canEdit {
                    Button(L10n.tr("settings.storage.groups.add"), systemImage: "plus") { store.openNew() }
                }
            }
        }
        .settingsControlsToast(store.toaster)
        .confirmationDialog(
            L10n.tr("settings.storage.groups.remove"),
            isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
            titleVisibility: .visible,
            presenting: removing
        ) { row in
            Button(L10n.tr("settings.storage.groups.remove"), role: .destructive) { store.remove(row.id) }
        } message: { row in
            Text(L10n.format("settings.storage.groups.remove.ask", row.name))
        }
        .sheet(isPresented: Binding(get: { info.editor != nil }, set: { if !$0 { store.closeEditor() } })) {
            StorageGroupEditorSheet(store: store)
        }
        .task { await store.watch() }
        .task { await store.load() }
    }

    private var list: some View {
        List {
            if info.busy {
                Section {
                    ProgressView()
                        .progressViewStyle(.linear)
                }
            }
            useSection
            if info.on {
                if info.groups.isEmpty {
                    Section {
                        Text(L10n.tr("settings.storage.groups.none"))
                            .font(.footnote)
                            .foregroundStyle(Theme.textMuted)
                    }
                }
                ForEach(info.groups) { row in
                    groupSection(row)
                }
                if !info.places.isEmpty {
                    placesSection
                }
            }
        }
        .refreshable { await store.refresh() }
    }

    private var useSection: some View {
        Section {
            Toggle(isOn: Binding(get: { info.on }, set: { store.setOn($0) })) {
                VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                    Text(L10n.tr("settings.storage.groups.use.label"))
                    Text(L10n.tr("settings.storage.groups.use.hint"))
                        .font(.footnote)
                        .foregroundStyle(Theme.textMuted)
                }
            }
            .disabled(!info.canEdit || info.busy)
        } header: {
            Text(L10n.tr("settings.storage.groups.use"))
        } footer: {
            Text(L10n.tr("settings.storage.groups.desc"))
        }
    }

    private var placesSection: some View {
        Section {
            ForEach(info.places) { line in
                Text(SettingsStorageText.kind(line.kind) + ": " + SettingsStorageText.place(line))
                    .font(.callout)
            }
        } header: {
            Text(L10n.tr("settings.storage.groups.place.title"))
        }
    }

    private func groupSection(_ row: StorageGroupRowInfo) -> some View {
        Section {
            VStack(alignment: .leading, spacing: Theme.Spacing.small) {
                groupHeader(row)
                Text(strategyLine(row))
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
                if row.folders.isEmpty {
                    Text(L10n.tr("settings.storage.groups.no.folders"))
                        .font(.footnote)
                        .foregroundStyle(Theme.textMuted)
                } else {
                    ForEach(row.folders) { folder in
                        Text(folder.label)
                            .font(.footnote)
                            .lineLimit(2)
                    }
                }
            }
            if info.canEdit {
                actions(row)
            }
        }
    }

    private func groupHeader(_ row: StorageGroupRowInfo) -> some View {
        HStack(spacing: Theme.Spacing.small) {
            Text(row.name)
                .font(.headline)
                .frame(maxWidth: .infinity, alignment: .leading)
            if info.canEdit && info.groups.count > 1 {
                Button {
                    store.move(row.id, -1)
                } label: {
                    Image(systemName: "chevron.up")
                }
                .disabled(!row.canUp || info.busy)
                .accessibilityLabel(L10n.tr("settings.storage.groups.up"))
                Button {
                    store.move(row.id, 1)
                } label: {
                    Image(systemName: "chevron.down")
                }
                .disabled(!row.canDown || info.busy)
                .accessibilityLabel(L10n.tr("settings.storage.groups.down"))
            }
            if row.enabled {
                StatusChip(text: L10n.format("settings.storage.groups.priority", row.position), tone: .info)
            } else {
                StatusChip(text: L10n.tr("settings.storage.groups.off"), tone: .idle)
            }
        }
        .buttonStyle(.borderless)
    }

    private func strategyLine(_ row: StorageGroupRowInfo) -> String {
        let strategy = SettingsStorageText.strategy(row.strategy)
        guard row.minFreeSpace > 0 else { return strategy }
        return strategy + " · " + L10n.format("settings.storage.groups.keeps", LibraryText.bytes(row.minFreeSpace))
    }

    @ViewBuilder
    private func actions(_ row: StorageGroupRowInfo) -> some View {
        Button(L10n.tr("settings.storage.groups.edit")) { store.openEdit(row.id) }
            .disabled(info.busy)
        if row.enabled {
            Button(L10n.tr("settings.storage.groups.turn.off")) { store.setEnabled(row.id, false) }
                .disabled(info.busy)
        } else {
            Button(L10n.tr("settings.storage.groups.turn.on")) { store.setEnabled(row.id, true) }
                .disabled(info.busy)
        }
        Button(L10n.tr("settings.storage.groups.remove"), role: .destructive) { removing = row }
            .disabled(info.busy)
    }
}
