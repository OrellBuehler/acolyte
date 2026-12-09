import SwiftUI

struct LibraryStatsFilesSheet: View {
    let store: LibraryStatsStore
    let files: LibraryStatsFilesInfo

    @Environment(\.openRoute) private var openRoute
    @Environment(\.dismiss) private var dismiss

    private var title: String {
        if files.bucket == "unchecked" {
            return LibraryStatsText.bucket(fact: files.fact, value: files.bucket)
        }
        return L10n.format(
            "library.stats.files.head",
            LibraryStatsText.fact(files.fact),
            LibraryStatsText.bucket(fact: files.fact, value: files.bucket)
        )
    }

    var body: some View {
        NavigationStack {
            List {
                header
                if let error = files.error {
                    NoticeBanner(text: error.localized)
                        .listRowSeparator(.hidden)
                }
                if files.groups.isEmpty {
                    rows
                } else {
                    results
                }
            }
            .listStyle(.plain)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.tr("library.close")) { dismiss() }
                }
            }
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.small) {
            Text(LibraryText.plural("library.stats.files.n", files.total))
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
            if !files.rows.isEmpty {
                HStack(spacing: Theme.Spacing.medium) {
                    Button {
                        store.checkFiles()
                    } label: {
                        Label(
                            files.checking ? L10n.tr("library.stats.checking") : L10n.tr("library.stats.check.now"),
                            systemImage: "arrow.clockwise"
                        )
                    }
                    .buttonStyle(.bordered)
                    .disabled(!files.canCheck)
                    if files.checking || files.checkedCount > 0 {
                        Text(LibraryText.plural("library.stats.files.n", files.checkedCount))
                            .font(.footnote)
                            .foregroundStyle(Theme.textMuted)
                    }
                }
            }
        }
        .listRowSeparator(.hidden)
    }

    @ViewBuilder
    private var rows: some View {
        ForEach(files.rows) { row in
            Button {
                open(row)
            } label: {
                VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                    HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.small) {
                        Text(verbatim: row.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Theme.accent)
                        Spacer(minLength: Theme.Spacing.small)
                        Text(LibraryText.bytes(row.size))
                            .font(.footnote)
                            .foregroundStyle(Theme.textMuted)
                            .monospacedDigit()
                    }
                    Text(verbatim: row.path)
                        .font(.footnote.monospaced())
                        .foregroundStyle(Theme.textMuted)
                }
            }
            .buttonStyle(.plain)
        }
        if files.loading {
            ProgressView()
                .frame(maxWidth: .infinity)
                .listRowSeparator(.hidden)
        } else if files.hasMore {
            Button(L10n.tr("library.stats.show.more")) { store.loadMoreFiles() }
                .frame(maxWidth: .infinity)
                .listRowSeparator(.hidden)
        } else if files.rows.isEmpty, files.error == nil {
            Text(L10n.tr("library.stats.files.none"))
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
                .listRowSeparator(.hidden)
        }
    }

    @ViewBuilder
    private var results: some View {
        ForEach(files.groups) { group in
            Section {
                ForEach(group.files) { row in
                    VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                        Text(verbatim: row.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Theme.text)
                        if !row.details.isEmpty {
                            Text(verbatim: row.details)
                                .font(.footnote)
                                .foregroundStyle(Theme.textMuted)
                        }
                        Text(verbatim: row.path)
                            .font(.footnote.monospaced())
                            .foregroundStyle(Theme.textMuted)
                    }
                }
            } header: {
                Text(L10n.format("library.stats.files.head", groupName(group.result), String(group.files.count)))
                    .textCase(nil)
                    .font(.headline)
                    .foregroundStyle(Theme.text)
            }
        }
    }

    private func groupName(_ result: LibraryStatsCheckResultID) -> String {
        switch result {
        case .failed: L10n.tr("library.stats.value.unknown")
        case .missing: L10n.tr("library.stats.group.missing")
        case .unsupported: L10n.tr("library.stats.value.unsupported")
        case .read: L10n.tr("library.stats.group.read")
        }
    }

    private func open(_ row: LibraryStatsFileRowInfo) {
        let route: Route = files.kind == "music"
            ? .musicLibraryArtist(titleId: row.titleId, tab: "")
            : .libraryTitle(id: row.titleId, kind: "", tmdb: "")
        dismiss()
        openRoute(route)
    }
}
