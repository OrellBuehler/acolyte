import SwiftUI

struct MusicSettingsApplySection: View {
    let info: MusicSettingsInfo
    let store: MusicSettingsStore

    var body: some View {
        Section {
            Toggle(
                L10n.tr("music.settings.existing.monitor"),
                isOn: Binding(get: { info.monitorNew }, set: { store.setMonitorNew($0) })
            )
            .disabled(info.applying)
            Button {
                Task { await store.apply() }
            } label: {
                if info.applying {
                    ProgressView()
                } else {
                    Text(L10n.tr("music.settings.existing.apply"))
                }
            }
            .disabled(!info.canApply)
            if info.dirty {
                Text(L10n.tr("music.settings.existing.save"))
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
            }
            if let applied = info.applied {
                Text(L10n.plural("music.settings.applied", applied))
                    .font(.callout)
                    .foregroundStyle(Theme.text)
            }
            if let error = info.applyError {
                Text(error.localized)
                    .font(.callout)
                    .foregroundStyle(Theme.failText)
            }
        } header: {
            Text(L10n.tr("music.settings.existing"))
        } footer: {
            Text(L10n.tr("music.settings.existing.hint"))
        }
    }
}
