import SwiftUI

struct StorageGroupEditorSheet: View {
    let store: SettingsStorageGroupsStore

    private var editor: StorageGroupEditorInfo? { store.info.editor }

    var body: some View {
        NavigationStack {
            Form {
                if let editor {
                    fields(editor)
                    foldersSection(editor)
                    if editor.order.count > 1 {
                        orderSection(editor)
                    }
                    if let error = editor.error {
                        Section { SettingsServerErrorText(error: error) }
                    }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("common.cancel")) { store.closeEditor() }
                        .disabled(editor?.saving == true)
                }
                ToolbarItem(placement: .confirmationAction) {
                    if editor?.saving == true {
                        ProgressView()
                    } else {
                        Button(L10n.tr("settings.storage.groups.save")) { store.save() }
                            .disabled(editor?.canSave != true)
                    }
                }
            }
        }
        .interactiveDismissDisabled(editor?.saving == true)
    }

    private var title: String {
        guard let editor else { return "" }
        return L10n.tr(editor.isNew ? "settings.storage.groups.add" : "settings.storage.groups.edit")
    }

    private func fields(_ editor: StorageGroupEditorInfo) -> some View {
        Section {
            StorageTextField(
                title: L10n.tr("settings.storage.groups.name"),
                text: editor.name,
                capitalize: true
            ) { store.setName($0) }
            Picker(
                L10n.tr("settings.storage.groups.strategy"),
                selection: Binding(get: { editor.strategy }, set: { store.setStrategy($0) })
            ) {
                ForEach(StorageStrategyID.allCases) { strategy in
                    Text(SettingsStorageText.strategy(strategy)).tag(strategy)
                }
            }
            Text(SettingsStorageText.strategyHint(editor.strategy))
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
            StorageTextField(
                title: L10n.tr("settings.storage.groups.min.free"),
                text: editor.minFreeGb,
                hint: L10n.tr("settings.storage.groups.min.free.hint"),
                keyboard: .decimalPad,
                invalid: !editor.minFreeValid
            ) { store.setMinFree($0) }
            Toggle(
                L10n.tr("settings.storage.groups.enabled"),
                isOn: Binding(get: { editor.enabled }, set: { store.setGroupEnabled($0) })
            )
        }
    }

    private func foldersSection(_ editor: StorageGroupEditorInfo) -> some View {
        Section {
            ForEach(editor.choices) { choice in
                folderRow(choice)
            }
        } header: {
            Text(L10n.tr("settings.storage.groups.folders"))
        }
    }

    private func folderRow(_ choice: StorageEditorFolderInfo) -> some View {
        Button {
            store.toggleFolder(choice.id, !choice.picked)
        } label: {
            HStack(spacing: Theme.Spacing.medium) {
                Image(systemName: choice.picked ? "checkmark.circle.fill" : "circle")
                    .foregroundStyle(choice.picked ? Theme.accent : Theme.textFaint)
                VStack(alignment: .leading, spacing: 2) {
                    Text(choice.label)
                        .font(.body)
                        .foregroundStyle(Theme.text)
                        .lineLimit(2)
                    Text(kindLine(choice))
                        .font(.footnote)
                        .foregroundStyle(Theme.textMuted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(choice.locked)
        .accessibilityAddTraits(choice.picked ? .isSelected : [])
    }

    private func kindLine(_ choice: StorageEditorFolderInfo) -> String {
        let kind = SettingsStorageText.kind(choice.kind)
        guard choice.locked else { return kind }
        return kind + " · " + L10n.format("settings.storage.groups.in.other", choice.otherGroup)
    }

    private func orderSection(_ editor: StorageGroupEditorInfo) -> some View {
        Section {
            ForEach(Array(editor.order.enumerated()), id: \.element.id) { index, choice in
                HStack(spacing: Theme.Spacing.small) {
                    Text(choice.label)
                        .font(.body)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Button {
                        store.moveFolder(choice.id, -1)
                    } label: {
                        Image(systemName: "chevron.up")
                    }
                    .disabled(index == 0)
                    .accessibilityLabel(L10n.tr("settings.storage.groups.up"))
                    Button {
                        store.moveFolder(choice.id, 1)
                    } label: {
                        Image(systemName: "chevron.down")
                    }
                    .disabled(index >= editor.order.count - 1)
                    .accessibilityLabel(L10n.tr("settings.storage.groups.down"))
                }
                .buttonStyle(.borderless)
            }
        } header: {
            Text(L10n.tr("settings.storage.groups.order"))
        } footer: {
            Text(L10n.tr("settings.storage.groups.order.hint"))
        }
    }
}

struct StorageTextField: View {
    let title: String
    let text: String
    var hint: String?
    var keyboard: UIKeyboardType = .default
    var invalid = false
    var capitalize = false
    let onChange: (String) -> Void
    @State private var value = ""

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
            Text(title)
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
            TextField(title, text: $value)
                .keyboardType(keyboard)
                .textInputAutocapitalization(capitalize ? .sentences : .never)
                .autocorrectionDisabled()
                .foregroundStyle(invalid ? Theme.failText : Theme.text)
            if let hint {
                Text(hint)
                    .font(.footnote)
                    .foregroundStyle(invalid ? Theme.failText : Theme.textMuted)
            }
        }
        .onAppear { value = text }
        .onChange(of: text) { _, new in if new != value { value = new } }
        .onChange(of: value) { _, new in if new != text { onChange(new) } }
    }
}
