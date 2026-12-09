import SwiftUI

struct RelinkView: View {
    let store: RelinkStore
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        Group {
            if let info = store.info {
                content(info)
            } else {
                ProgressView()
            }
        }
        .navigationTitle(L10n.tr("cleanup.relink"))
        .navigationBarTitleDisplayMode(.inline)
        .task { await store.watch() }
        .task { await store.driver.load() }
    }

    private func content(_ info: RelinkInfo) -> some View {
        Form {
            Section {
                if !info.label.isEmpty {
                    Text(info.label).font(.headline)
                }
                if !info.folderName.isEmpty {
                    Text(L10n.format("cleanup.relink.note", info.folderName)).font(.callout)
                }
                RelinkFolderField(title: L10n.tr("cleanup.relink.folder"), text: info.folder) { store.driver.setFolder($0) }
                if let error = info.error {
                    Text(LibraryText.error(error)).font(.footnote).foregroundStyle(Theme.failText)
                }
            }
            if !info.found.isEmpty {
                Section(L10n.tr("cleanup.relink.found")) {
                    ForEach(info.found) { found in
                        Button {
                            store.driver.setFolder(found.folder)
                        } label: {
                            HStack(spacing: Theme.Spacing.small) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(found.folder).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(2)
                                    if found.found > 0 {
                                        Text(L10n.plural("library.codecs.files", found.found)).font(.footnote).foregroundStyle(Theme.textMuted)
                                    }
                                }
                                Spacer(minLength: 0)
                                if info.folder == found.folder {
                                    Image(systemName: "checkmark").foregroundStyle(Theme.accent)
                                }
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            Section {
                Button {
                    store.run { await $0.save() }
                } label: {
                    HStack {
                        if info.saving { ProgressView() }
                        Text(L10n.tr("cleanup.relink.go"))
                    }
                }
                .disabled(!info.canSave)
            }
        }
        .onChange(of: info.done) { _, done in
            if done { dismiss() }
        }
    }
}

private struct RelinkFolderField: View {
    let title: String
    let text: String
    let onChange: @MainActor (String) -> Void
    @State private var value = ""

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
            Text(title)
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
            TextField(title, text: $value)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.done)
        }
        .onAppear { value = text }
        .onChange(of: text) { _, new in if new != value { value = new } }
        .onChange(of: value) { _, new in if new != text { onChange(new) } }
    }
}
