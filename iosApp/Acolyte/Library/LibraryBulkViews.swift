import SwiftUI

struct LibraryFolderChips: View {
    let options: [FilterOptionInfo]
    let select: @MainActor (Int64) -> Void

    private var items: [Int64] {
        [0] + options.map { Int64($0.id) ?? 0 }
    }

    private var current: Int64 {
        options.first(where: { $0.selected }).flatMap { Int64($0.id) } ?? 0
    }

    private func folderText(_ id: Int64) -> String {
        guard id != 0, let option = options.first(where: { Int64($0.id) == id }) else {
            return L10n.tr("library.filter.any.folder")
        }
        return LibraryGridText.countedText(option.label, option.count)
    }

    var body: some View {
        ChipRow(items: items, selected: current, label: { id in folderText(id) }) { id in
            if id == 0 {
                if current != 0 { select(current) }
            } else {
                select(id)
            }
        }
        .padding(.vertical, Theme.Spacing.small)
    }
}

struct LibraryGroupMissing: View {
    let group: LibraryGroupInfo
    let keepComplete: @MainActor (Bool) -> Void
    let addAll: @MainActor () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.small) {
            summary
            if group.coming > 0 {
                muted(L10n.plural("library.missing.coming", group.coming))
            }
            ForEach(group.missing) { movie in
                movieRow(movie)
            }
            if group.canKeep {
                keepToggle
            }
            if group.addable > 0 {
                Button(L10n.tr("library.missing.add.all"), systemImage: "plus") {
                    addAll()
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private var summary: some View {
        if !group.lookedUp {
            muted(L10n.tr("library.missing.loading"))
        } else if group.unread {
            muted(L10n.tr("library.missing.unread"))
        } else if group.missing.isEmpty {
            if group.coming == 0 {
                muted(L10n.tr("library.missing.none"))
            }
        } else {
            muted(L10n.plural("library.missing.count", group.missing.count))
        }
    }

    private func muted(_ text: String) -> some View {
        Text(text)
            .font(.footnote)
            .foregroundStyle(Theme.textMuted)
    }

    private func movieRow(_ movie: LibraryMissingInfo) -> some View {
        HStack(spacing: Theme.Spacing.small) {
            LibraryPosterThumb(source: movie.poster, name: movie.name, width: 32)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: movie.name)
                    .font(.subheadline)
                    .foregroundStyle(Theme.text)
                    .lineLimit(2)
                if movie.year > 0 {
                    Text(verbatim: String(movie.year))
                        .font(.footnote)
                        .foregroundStyle(Theme.textMuted)
                }
            }
            Spacer(minLength: Theme.Spacing.small)
            if movie.added {
                muted(L10n.tr("library.missing.added"))
            }
        }
        .accessibilityElement(children: .combine)
    }

    private var keepToggle: some View {
        Toggle(isOn: Binding(get: { group.keepComplete }, set: { keepComplete($0) })) {
            VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                Text(L10n.tr("library.missing.keep"))
                    .font(.subheadline)
                Text(L10n.tr("library.missing.keep.hint"))
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
            }
        }
        .tint(Theme.accent)
    }
}

struct LibraryAddMissingItem: Identifiable {
    let id = UUID()
    let store: AddTitleStore
}

struct LibraryAddMissingSheet: View {
    let store: AddTitleStore
    @State private var title = TitleStore(kind: "movie", tmdb: "", libraryId: 0, openLibrary: false)
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            AddTitleView(store: store, title: title, finish: { dismiss() })
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button(L10n.tr("title.close")) { dismiss() }
                    }
                }
        }
        .presentationDragIndicator(.visible)
    }
}

struct LibraryRemoveReviewSheet: View {
    let store: LibraryStore
    let review: LibraryRemoveReviewInfo

    var body: some View {
        NavigationStack {
            Form {
                optionsSection
                summarySection
                if let error = review.error {
                    Section {
                        NoticeBanner(text: LibraryText.error(error))
                            .listRowInsets(EdgeInsets())
                            .listRowBackground(Color.clear)
                    }
                }
            }
            .navigationTitle(LibraryText.plural("library.remove.title", review.titles))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("library.cancel")) { store.cancelRemove() }
                        .disabled(review.running)
                }
                ToolbarItem(placement: .confirmationAction) {
                    if review.running {
                        ProgressView()
                    } else {
                        Button(L10n.tr("library.action.remove"), role: .destructive) { store.applyRemove() }
                            .disabled(!review.canConfirm)
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .interactiveDismissDisabled(review.running)
        .reauthSheet(store.reauth)
    }

    private var optionsSection: some View {
        Section {
            if !review.handsOff {
                Toggle(isOn: Binding(get: { review.deleteFiles }, set: { store.setRemoveFiles($0) })) {
                    toggleLabel(L10n.tr("library.remove.delete.files"), L10n.tr("library.remove.delete.files.hint"))
                }
                .tint(Theme.accent)
                .disabled(review.running)
            }
            Toggle(isOn: Binding(get: { review.neverAdd }, set: { store.setRemoveNeverAdd($0) })) {
                toggleLabel(L10n.tr("library.remove.never.add"), L10n.tr("library.remove.never.add.hint"))
            }
            .tint(Theme.accent)
            .disabled(review.running)
        }
    }

    private func toggleLabel(_ title: String, _ hint: String) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
            Text(title)
            Text(hint)
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
        }
    }

    private var summarySection: some View {
        Section {
            if review.checking {
                HStack(spacing: Theme.Spacing.small) {
                    ProgressView()
                    Text(L10n.tr("library.remove.checking"))
                        .foregroundStyle(Theme.textMuted)
                }
            } else {
                summaryLines
            }
        }
    }

    @ViewBuilder
    private var summaryLines: some View {
        Text(LibraryText.plural("library.remove.leave", review.toGo))
        if review.filesShown {
            if review.files > 0 {
                muted(LibraryText.plural("library.remove.files", review.files, LibraryText.bytes(review.bytes)))
            }
            if review.subtitles > 0 {
                muted(LibraryText.plural("library.remove.subtitles", review.subtitles))
            }
            if review.deleteAtOnce {
                muted(L10n.tr("library.remove.at.once"))
            } else {
                muted(L10n.format("library.remove.hold", review.holdingDays))
            }
        } else {
            muted(L10n.tr("library.remove.files.stay"))
        }
        if review.activeDownloads > 0 {
            muted(LibraryText.plural("library.remove.active", review.activeDownloads))
        }
        if review.filesShown, !review.kept.isEmpty {
            Text(L10n.tr("library.remove.kept.head"))
                .font(.subheadline.weight(.semibold))
            ForEach(review.kept) { kept in
                muted(keptText(kept))
            }
        }
        if !review.protectedNames.isEmpty {
            muted(L10n.format("library.remove.protected", review.protectedNames.joined(separator: ", ")))
        }
        if !review.failedNames.isEmpty {
            muted(L10n.format("library.remove.failed", review.failedNames.joined(separator: ", ")))
        }
    }

    private func muted(_ text: String) -> some View {
        Text(text)
            .font(.footnote)
            .foregroundStyle(Theme.textMuted)
    }

    private func keptText(_ kept: LibraryRemoveKeptInfo) -> String {
        switch kept.reason {
        case "found": L10n.format("library.remove.kept.found", kept.count)
        case "look_only": L10n.format("library.remove.kept.look.only", kept.count)
        case "missing": L10n.format("library.remove.kept.missing", kept.count)
        case "error": L10n.format("library.remove.kept.error", kept.count)
        default: L10n.format("library.remove.kept.protected", kept.count)
        }
    }
}

struct LibraryRelinkReviewSheet: View {
    let store: LibraryStore
    let review: LibraryRelinkReviewInfo

    var body: some View {
        NavigationStack {
            Form {
                content
                if let error = review.error {
                    Section {
                        NoticeBanner(text: LibraryText.error(error))
                            .listRowInsets(EdgeInsets())
                            .listRowBackground(Color.clear)
                    }
                }
            }
            .navigationTitle(L10n.tr("library.relink.title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(review.isEmpty ? L10n.tr("library.close") : L10n.tr("library.cancel")) { store.cancelRelink() }
                        .disabled(review.running)
                }
                if !review.isEmpty {
                    ToolbarItem(placement: .confirmationAction) {
                        if review.running {
                            ProgressView()
                        } else {
                            Button(LibraryText.plural("library.relink.apply", review.linkCount)) { store.applyRelink() }
                                .disabled(!review.canConfirm)
                        }
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .interactiveDismissDisabled(review.running)
        .reauthSheet(store.reauth)
    }

    @ViewBuilder
    private var content: some View {
        if review.checking {
            Section {
                HStack(spacing: Theme.Spacing.small) {
                    ProgressView()
                    Text(L10n.tr("library.relink.checking"))
                        .foregroundStyle(Theme.textMuted)
                }
            }
        } else if review.isEmpty {
            Section {
                Text(L10n.tr("library.relink.none"))
                    .foregroundStyle(Theme.textMuted)
            }
        } else {
            Section {
                ForEach(review.rows) { row in
                    rowView(row)
                }
            } header: {
                Text(L10n.tr("library.relink.text"))
                    .textCase(nil)
            } footer: {
                if review.fine > 0 {
                    Text(LibraryText.plural("library.relink.fine", review.fine))
                }
            }
        }
    }

    private func rowTitle(_ row: LibraryRelinkRowInfo) -> String {
        if row.label.isEmpty { return row.name }
        return L10n.format("library.relink.row", row.name, row.label)
    }

    private func optionText(_ option: LibraryRelinkOptionInfo) -> String {
        L10n.format("library.relink.found", option.folder, option.found)
    }

    private func rowView(_ row: LibraryRelinkRowInfo) -> some View {
        HStack(alignment: .top, spacing: Theme.Spacing.medium) {
            Button {
                store.toggleRelink(row.key)
            } label: {
                Image(systemName: row.ticked ? "checkmark.circle.fill" : "circle")
                    .font(.title3)
                    .foregroundStyle(row.ticked ? Theme.accent : Theme.textFaint)
            }
            .buttonStyle(.borderless)
            .disabled(review.running || row.chosen.isEmpty)
            .accessibilityLabel(rowTitle(row))
            .accessibilityAddTraits(row.ticked ? .isSelected : [])
            VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                Text(verbatim: rowTitle(row))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Theme.text)
                Text(L10n.format("library.relink.missing", row.missing, row.folder))
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
                folderMenu(row)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    @ViewBuilder
    private func folderMenu(_ row: LibraryRelinkRowInfo) -> some View {
        if row.options.isEmpty {
            Text(L10n.tr("library.relink.no.folder"))
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
        } else {
            Menu {
                ForEach(row.options) { option in
                    Button {
                        store.chooseRelink(row.key, option.folder)
                    } label: {
                        if option.folder == row.chosen {
                            Label(optionText(option), systemImage: "checkmark")
                        } else {
                            Text(optionText(option))
                        }
                    }
                }
            } label: {
                HStack(spacing: Theme.Spacing.xSmall) {
                    Text(verbatim: row.chosen.isEmpty ? L10n.tr("library.relink.several") : row.chosen)
                        .font(.footnote)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.caption)
                }
            }
            .disabled(review.running)
        }
    }
}
