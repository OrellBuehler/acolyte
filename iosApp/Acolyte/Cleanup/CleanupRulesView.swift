import SwiftUI

struct CleanupRulesView: View {
    @State private var store = CleanupRulesStore()
    @State private var removing: CleanupRuleInfo?

    private var info: CleanupRulesInfo { store.info }

    var body: some View {
        Group {
            if !info.allowed {
                NotAllowedView()
            } else {
                StatusContent(load: info.load, isEmpty: info.isEmpty, reload: { await store.refresh() }) {
                    empty
                } content: {
                    list
                }
            }
        }
        .navigationTitle(L10n.tr("cleanup.title"))
        .toolbar {
            if info.allowed && info.load.phase == .ready {
                ToolbarItem(placement: .primaryAction) {
                    Button(L10n.tr("cleanup.add"), systemImage: "plus") { store.openNew() }
                }
            }
        }
        .sheet(isPresented: Binding(get: { info.editor != nil }, set: { if !$0 { store.closeEditor() } })) {
            CleanupEditorSheet(store: store)
        }
        .sheet(isPresented: Binding(get: { info.preview != nil && info.editor == nil }, set: { if !$0 { store.closePreview() } })) {
            CleanupPreviewSheet(store: store)
        }
        .alert(L10n.tr("cleanup.remove"), isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } })) {
            Button(L10n.tr("cleanup.remove"), role: .destructive) {
                if let id = removing?.id { store.remove(id) }
            }
            Button(L10n.tr("common.cancel"), role: .cancel) {}
        } message: {
            Text(L10n.format("cleanup.remove.ask", removing?.name ?? ""))
        }
        .cleanupNotice(info.notice) { store.dismissNotice($0) }
        .task { await store.watch() }
        .task { await store.load() }
    }

    private var empty: some View {
        VStack(spacing: Theme.Spacing.medium) {
            if !info.watchHistory {
                NoticeBanner(text: L10n.tr("cleanup.watch.off"))
                    .padding(.horizontal, Theme.Spacing.screen)
            }
            ContentUnavailableView {
                Label(L10n.tr("cleanup.none"), systemImage: "trash.circle")
            } description: {
                Text(L10n.tr("cleanup.about"))
            } actions: {
                Button(L10n.tr("cleanup.add")) { store.openNew() }
                    .buttonStyle(.borderedProminent)
            }
        }
    }

    private var list: some View {
        List {
            Section {
                Text(L10n.tr("cleanup.about"))
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
                if !info.watchHistory {
                    NoticeBanner(text: L10n.tr("cleanup.watch.off"))
                }
                if let error = info.load.error {
                    NoticeBanner(text: error.localized)
                }
            }
            Section {
                ForEach(info.rows) { rule in
                    CleanupRuleRowView(
                        rule: rule,
                        edit: { store.openEdit(rule.id) },
                        preview: { store.previewRule(rule.id) },
                        turnOn: { store.turnOn(rule.id) },
                        turnOff: { store.turnOff(rule.id) },
                        remove: { removing = rule }
                    )
                }
            }
        }
        .refreshable { await store.refresh() }
    }
}

private struct CleanupRuleRowView: View {
    let rule: CleanupRuleInfo
    let edit: () -> Void
    let preview: () -> Void
    let turnOn: () -> Void
    let turnOff: () -> Void
    let remove: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.small) {
            HStack(alignment: .top, spacing: Theme.Spacing.small) {
                Button(action: edit) {
                    VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                        Text(rule.name)
                            .font(.headline)
                            .foregroundStyle(Theme.text)
                            .multilineTextAlignment(.leading)
                        Text(CleanupText.kind(rule.kind))
                            .font(.footnote)
                            .foregroundStyle(Theme.textMuted)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                if rule.busy {
                    ProgressView()
                } else {
                    StatusChip(text: CleanupText.state(rule.state), tone: CleanupText.tone(rule.state))
                }
                menu
            }
            Text(CleanupText.lineText(rule.line))
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
            if rule.state != .on && !rule.canTurnOn {
                Text(L10n.tr("cleanup.needs.preview"))
                    .font(.footnote)
                    .foregroundStyle(Theme.waitText)
            }
        }
        .padding(.vertical, Theme.Spacing.xSmall)
    }

    private var menu: some View {
        Menu {
            Button(L10n.tr("cleanup.preview"), systemImage: "eye", action: preview)
            if rule.state == .on {
                Button(L10n.tr("cleanup.turn.off"), systemImage: "pause.circle", action: turnOff)
            } else if rule.canTurnOn {
                Button(L10n.tr("cleanup.turn.on"), systemImage: "play.circle", action: turnOn)
            }
            Button(L10n.tr("cleanup.edit"), systemImage: "pencil", action: edit)
            Button(L10n.tr("cleanup.remove"), systemImage: "trash", role: .destructive, action: remove)
        } label: {
            Image(systemName: "ellipsis.circle")
                .font(.title3)
                .foregroundStyle(Theme.accentText)
        }
        .disabled(rule.busy)
        .accessibilityLabel(rule.name)
    }
}
