import SwiftUI

struct CleanupEditorSheet: View {
    let store: CleanupRulesStore
    @State private var name = ""
    @State private var collection = ""

    private var info: CleanupRulesInfo { store.info }

    var body: some View {
        NavigationStack {
            Form {
                if let editor = info.editor {
                    nameSection(editor)
                    conditionsSection(editor)
                    afterSection(editor)
                    if let error = editor.error {
                        Section {
                            Text(LibraryText.error(error))
                                .font(.callout)
                                .foregroundStyle(Theme.failText)
                        }
                    }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("common.cancel")) { store.closeEditor() }
                }
                ToolbarItemGroup(placement: .primaryAction) {
                    Button(L10n.tr("cleanup.preview")) { store.previewDraft() }
                        .disabled(!(info.editor?.canSave ?? false))
                    if info.editor?.saving == true {
                        ProgressView()
                    } else {
                        Button(L10n.tr("cleanup.save")) { store.save() }
                            .disabled(!(info.editor?.canSave ?? false))
                    }
                }
            }
        }
        .sheet(isPresented: Binding(get: { info.preview != nil }, set: { if !$0 { store.closePreview() } })) {
            CleanupPreviewSheet(store: store)
        }
        .onAppear {
            name = info.editor?.name ?? ""
            collection = info.editor?.collection ?? ""
        }
        .onChange(of: collection) { _, value in store.setCollection(value) }
        .onChange(of: name) { _, value in store.setName(value) }
        .onChange(of: info.editor?.name) { _, value in
            if let value, value != name { name = value }
        }
    }

    private var title: String {
        info.editor?.isNew == false ? L10n.tr("cleanup.edit") : L10n.tr("cleanup.add")
    }

    private func nameSection(_ editor: CleanupEditorInfo) -> some View {
        Section {
            TextField(L10n.tr("cleanup.name"), text: $name)
                .autocorrectionDisabled()
            Picker(L10n.tr("cleanup.kind"), selection: Binding(get: { editor.kind }, set: { store.setKind($0) })) {
                Text(L10n.tr("cleanup.movies")).tag("movie")
                Text(L10n.tr("cleanup.shows")).tag("show")
            }
            .pickerStyle(.segmented)
            Picker(L10n.tr("cleanup.folder"), selection: Binding(get: { editor.folder }, set: { store.setFolder($0) })) {
                Text(L10n.tr("cleanup.all.folders")).tag(Int64(0))
                ForEach(info.folders) { folder in
                    Text(folder.label).tag(folder.id)
                }
            }
        }
    }

    private func conditionsSection(_ editor: CleanupEditorInfo) -> some View {
        Section {
            Toggle(
                L10n.tr("cleanup.finished"),
                isOn: Binding(get: { editor.finished }, set: { store.setFinished($0) })
            )
            .disabled(!info.watchHistory)
            if editor.finished {
                CleanupDaysField(
                    text: editor.finishedDays.map { String($0) } ?? "",
                    suffix: L10n.tr("cleanup.days.ago"),
                    onChange: { store.setFinishedDays($0) }
                )
                peopleRows(editor)
            }
            CleanupDaysField(
                title: L10n.tr("cleanup.last.watched"),
                text: editor.lastWatched.map { String($0) } ?? "",
                suffix: L10n.tr("cleanup.days.ago"),
                onChange: { store.setLastWatched($0) }
            )
            CleanupDaysField(
                title: L10n.tr("cleanup.added.unwatched"),
                text: editor.addedUnwatched.map { String($0) } ?? "",
                suffix: L10n.tr("cleanup.days.ago"),
                onChange: { store.setAddedUnwatched($0) }
            )
            if !info.users.isEmpty {
                askerRows(editor)
            }
            VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                Text(L10n.tr("cleanup.in.collection"))
                TextField(L10n.tr("cleanup.collection.example"), text: $collection)
                    .textFieldStyle(.roundedBorder)
                    .autocorrectionDisabled()
                Text(L10n.tr("cleanup.collection.hint"))
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
            }
        } header: {
            Text(L10n.tr("cleanup.when"))
        } footer: {
            Text(L10n.tr("cleanup.all.must"))
        }
    }

    @ViewBuilder
    private func peopleRows(_ editor: CleanupEditorInfo) -> some View {
        if !info.people.isEmpty {
            Text(L10n.tr("cleanup.who"))
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
            ForEach(info.people) { person in
                Toggle(isOn: Binding(get: { editor.people.contains(person.key) }, set: { _ in store.togglePerson(person.key) })) {
                    VStack(alignment: .leading) {
                        Text(person.name)
                        if !person.server.isEmpty {
                            Text(person.server)
                                .font(.footnote)
                                .foregroundStyle(Theme.textMuted)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func askerRows(_ editor: CleanupEditorInfo) -> some View {
        Text(L10n.tr("cleanup.asked.by"))
            .font(.footnote)
            .foregroundStyle(Theme.textMuted)
        ForEach(info.users) { user in
            Toggle(user.label, isOn: Binding(get: { editor.askedBy.contains(user.id) }, set: { _ in store.toggleAsker(user.id) }))
        }
    }

    private func afterSection(_ editor: CleanupEditorInfo) -> some View {
        Section {
            CleanupDaysField(
                title: L10n.tr("cleanup.grace"),
                text: editor.grace.map { String($0) } ?? "",
                suffix: L10n.tr("cleanup.days"),
                onChange: { store.setGrace($0) }
            )
            Toggle(L10n.tr("cleanup.never.add"), isOn: Binding(get: { editor.neverAdd }, set: { store.setNeverAdd($0) }))
            Toggle(L10n.tr("cleanup.plex.label"), isOn: Binding(get: { editor.plexLabel }, set: { store.setPlexLabel($0) }))
        } footer: {
            Text(L10n.tr("cleanup.safety"))
        }
    }
}
