import SwiftUI

struct CleanupPreviewSheet: View {
    let store: CleanupRulesStore

    private var info: CleanupRulesInfo { store.info }

    private var turnOnRule: CleanupRuleInfo? {
        guard let id = store.previewRuleId else { return nil }
        return info.rows.first { $0.id == id && $0.state != .on && $0.canTurnOn }
    }

    var body: some View {
        NavigationStack {
            Group {
                if let preview = info.preview {
                    content(preview)
                } else {
                    Color.clear
                }
            }
            .navigationTitle(L10n.format("cleanup.preview.of", info.preview?.name ?? ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("library.close")) { store.closePreview() }
                }
                if let rule = turnOnRule {
                    ToolbarItem(placement: .primaryAction) {
                        Button(L10n.tr("cleanup.turn.on")) {
                            store.turnOn(rule.id)
                            store.closePreview()
                        }
                    }
                }
            }
            .cleanupNotice(info.notice) { store.dismissNotice($0) }
        }
    }

    @ViewBuilder
    private func content(_ preview: CleanupPreviewInfo) -> some View {
        if preview.loading {
            LoadingStateView()
        } else if let error = preview.error {
            ContentUnavailableView {
                Label(L10n.tr("cleanup.preview.failed"), systemImage: "exclamationmark.triangle")
            } description: {
                Text(LibraryText.error(error))
            }
        } else if preview.isEmpty {
            EmptyStateView(title: L10n.tr("cleanup.nothing"), systemImage: "checkmark.circle")
        } else {
            list(preview)
        }
    }

    private func list(_ preview: CleanupPreviewInfo) -> some View {
        List {
            Section {
                Text(CleanupText.previewLine(preview))
                    .font(.callout.weight(.semibold))
                if preview.unread {
                    NoticeBanner(text: L10n.tr("cleanup.unread"))
                }
                if preview.tooWide {
                    NoticeBanner(text: L10n.tr("cleanup.too.wide"))
                }
            }
            if !preview.matches.isEmpty {
                Section {
                    ForEach(preview.matches) { match in
                        CleanupMatchRow(match: match) { store.keep(match.titleId) }
                    }
                }
            }
            if !preview.skipped.isEmpty {
                Section {
                    ForEach(preview.skipped) { match in
                        CleanupSkippedRow(match: match)
                    }
                } header: {
                    Text(L10n.tr("cleanup.skipped"))
                }
            }
        }
    }
}

private struct CleanupMatchRow: View {
    let match: CleanupMatchInfo
    let keep: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: Theme.Spacing.medium) {
            VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                Text(CleanupText.titleName(match.name, year: match.year))
                    .font(.subheadline.weight(.semibold))
                Text(CleanupText.bytes(match.bytes))
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
                if !match.why.isEmpty {
                    Text(match.why.map { CleanupText.why($0) }.joined(separator: " · "))
                        .font(.footnote)
                        .foregroundStyle(Theme.textFaint)
                }
            }
            Spacer(minLength: 0)
            Button(L10n.tr("cleanup.keep"), action: keep)
                .buttonStyle(.bordered)
                .controlSize(.small)
        }
        .padding(.vertical, Theme.Spacing.xSmall)
    }
}

private struct CleanupSkippedRow: View {
    let match: CleanupMatchInfo

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
            Text(CleanupText.titleName(match.name, year: match.year))
                .font(.subheadline.weight(.semibold))
            Text(CleanupText.bytes(match.bytes))
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
            Text(CleanupText.skip(match.skip))
                .font(.footnote)
                .foregroundStyle(Theme.waitText)
        }
        .padding(.vertical, Theme.Spacing.xSmall)
    }
}
