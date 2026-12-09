import SwiftUI

struct LibraryWaveDialogs: ViewModifier {
    let store: LibraryStore
    @Binding var tagsMode: LibraryTagsModeID?
    @Binding var showRename: Bool
    @Binding var confirmBetter: Bool

    func body(content: Content) -> some View {
        content
            .sheet(item: $tagsMode) { mode in
                LibraryTagsSheet(store: store, mode: mode)
            }
            .sheet(isPresented: $showRename) {
                LibraryRenameSheet(titleIds: store.info.selected.sorted())
            }
            .confirmationDialog(
                LibraryText.plural("library.search.better.title", store.info.betterCount),
                isPresented: $confirmBetter,
                titleVisibility: .visible
            ) {
                Button(L10n.tr("library.search")) {
                    store.searchAllBetter()
                }
                Button(L10n.tr("library.cancel"), role: .cancel) {}
            } message: {
                Text(L10n.tr("library.search.missing.note"))
            }
    }
}

struct LibraryRenameSheet: View {
    let titleIds: [Int64]

    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            LibraryRenameView(titleIds: titleIds)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button(L10n.tr("library.close")) { dismiss() }
                    }
                }
        }
    }
}

struct LibraryTagsSheet: View {
    let store: LibraryStore
    let mode: LibraryTagsModeID

    @State private var text = ""
    @Environment(\.dismiss) private var dismiss

    private var picked: [String] {
        text.split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
    }

    private var title: String {
        switch mode {
        case .add: L10n.tr("library.action.tags.add")
        case .remove: L10n.tr("library.action.tags.remove")
        case .replace: L10n.tr("library.action.tags.replace")
        }
    }

    private var hint: String {
        mode == .replace ? L10n.tr("library.tags.replace.hint") : L10n.tr("library.tags.hint")
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(L10n.tr("library.tags.field"), text: $text)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .onChange(of: text) { _, value in
                            if value.count > 512 {
                                text = String(value.prefix(512))
                            }
                        }
                } header: {
                    Text(LibraryText.plural("library.selected", store.info.selectedCount))
                        .textCase(nil)
                } footer: {
                    Text(hint)
                }
                if !store.info.tagOptions.isEmpty {
                    Section(L10n.tr("library.tags.yours")) {
                        suggestions
                    }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("library.cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(title) {
                        store.retagSelected(mode, picked)
                        dismiss()
                    }
                    .disabled(picked.isEmpty && mode != .replace)
                }
            }
            .task { await store.loadTagOptions() }
        }
        .presentationDetents([.medium, .large])
    }

    private var suggestions: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: Theme.Spacing.small) {
                ForEach(store.info.tagOptions, id: \.self) { tag in
                    suggestion(tag)
                }
            }
        }
    }

    private func suggestion(_ tag: String) -> some View {
        Button {
            let current = picked
            if !current.contains(tag) {
                text = (current + [tag]).joined(separator: ", ")
            }
        } label: {
            Text(verbatim: tag)
                .font(.footnote.weight(.medium))
                .foregroundStyle(Theme.text)
                .lineLimit(1)
                .padding(.horizontal, 10)
                .frame(height: 28)
                .background(Theme.surfaceRaised, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}
