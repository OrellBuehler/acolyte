import SwiftUI

struct LeavingSoonView: View {
    @State private var store = LeavingSoonStore()
    @Environment(\.openRoute) private var openRoute

    private var info: LeavingSoonInfo { store.info }

    var body: some View {
        StatusContent(load: info.load, isEmpty: info.isEmpty, reload: { await store.refresh() }) {
            EmptyStateView(title: L10n.tr("cleanup.leaving.none"), systemImage: "hourglass")
        } content: {
            list
        }
        .navigationTitle(L10n.tr("cleanup.leaving.soon"))
        .cleanupNotice(info.notice) { store.dismissNotice($0) }
        .task { await store.watch() }
        .task { await store.load() }
    }

    private var list: some View {
        List {
            if let error = info.load.error {
                NoticeBanner(text: error.localized)
                    .listRowSeparator(.hidden)
            }
            Text(info.canKeep ? L10n.tr("cleanup.leaving.note.staff") : L10n.tr("cleanup.leaving.note"))
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
                .listRowSeparator(.hidden)
            ForEach(info.rows) { row in
                LeavingRowView(
                    row: row,
                    canKeep: info.canKeep,
                    open: { openRoute(.libraryTitle(id: row.id, kind: row.kind, tmdb: "")) },
                    keep: { store.keep(row.id) }
                )
            }
        }
        .listStyle(.plain)
        .refreshable { await store.refresh() }
    }
}

private struct LeavingRowView: View {
    let row: LeavingRowInfo
    let canKeep: Bool
    let open: () -> Void
    let keep: () -> Void

    var body: some View {
        HStack(alignment: .center, spacing: Theme.Spacing.medium) {
            Button(action: open) {
                HStack(alignment: .top, spacing: Theme.Spacing.medium) {
                    LibraryPosterThumb(source: row.poster, name: row.name)
                    VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                        Text(CleanupText.titleName(row.name, year: row.year))
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Theme.text)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                        Text(CleanupText.leaving(leavesAt: row.leavesAt, daysLeft: row.daysLeft))
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(row.daysLeft <= 1 ? Theme.waitText : Theme.textMuted)
                            .multilineTextAlignment(.leading)
                        Text(CleanupText.bytes(row.bytes))
                            .font(.footnote)
                            .foregroundStyle(Theme.textFaint)
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if canKeep {
                Button(L10n.tr("cleanup.keep"), action: keep)
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                    .disabled(row.busy)
            }
        }
        .padding(.vertical, Theme.Spacing.xSmall)
    }
}
