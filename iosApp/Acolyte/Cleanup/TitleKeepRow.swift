import SwiftUI

struct TitleKeepRow: View {
    @State private var store: TitleKeepStore

    init(libraryId: Int64) {
        _store = State(initialValue: TitleKeepStore(titleId: libraryId))
    }

    private var info: TitleKeepInfo { store.info }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Color.clear
                .frame(height: 0)
                .accessibilityHidden(true)
            if info.visible {
                if info.canKeep {
                    staff
                } else {
                    NoticeBanner(text: leavingText)
                        .padding(.horizontal, Theme.Spacing.screen)
                        .padding(.top, Theme.Spacing.medium)
                }
            }
        }
        .task { await store.watch() }
        .task { await store.load() }
        .task(id: info.notice?.seq) {
            guard let seq = info.notice?.seq else { return }
            try? await Task.sleep(for: .seconds(5))
            store.dismissNotice(seq)
        }
    }

    private var staff: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.small) {
            Toggle(isOn: Binding(get: { info.keep }, set: { store.setKeep($0) })) {
                Text(L10n.tr("cleanup.keep.label"))
            }
            .disabled(info.busy)
            if info.leaving {
                Text(CleanupText.leaving(leavesAt: info.leavesAt, daysLeft: info.daysLeft))
                    .font(.footnote)
                    .foregroundStyle(Theme.waitText)
            }
            if let notice = info.notice {
                Text(CleanupText.notice(notice))
                    .font(.footnote)
                    .foregroundStyle(notice.kind == .failed ? Theme.failText : Theme.textMuted)
            }
        }
        .padding(Theme.Spacing.large)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: Theme.Radius.card, style: .continuous))
        .padding(.horizontal, Theme.Spacing.screen)
        .padding(.top, Theme.Spacing.medium)
    }

    private var leavingText: String {
        [L10n.tr("cleanup.leaving.soon"), CleanupText.leavesOn(info.leavesAt), L10n.tr("cleanup.watch.before")]
            .filter { !$0.isEmpty }
            .joined(separator: "\n")
    }
}
