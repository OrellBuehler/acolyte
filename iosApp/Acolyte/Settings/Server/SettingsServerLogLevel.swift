import SwiftUI

extension SettingsServerWords {
    static let writeLevels = ["error", "warn", "info", "verbose"]

    static func writeLevel(_ level: String) -> String {
        switch level {
        case "error": L10n.tr("settings.server.logs.write.error")
        case "warn": L10n.tr("settings.server.logs.write.warn")
        case "verbose": L10n.tr("settings.server.logs.write.verbose")
        default: L10n.tr("settings.server.logs.write.info")
        }
    }
}

struct SettingsLogLevelSection: View {
    let info: SettingsServerLogsInfo
    let setLevel: (String) -> Void

    var body: some View {
        Section {
            Picker(
                L10n.tr("settings.server.logs.write.level"),
                selection: Binding(get: { info.writeLevel }, set: { setLevel($0) })
            ) {
                ForEach(SettingsServerWords.writeLevels, id: \.self) { level in
                    Text(SettingsServerWords.writeLevel(level)).tag(level)
                }
            }
            .disabled(!info.canSetLevel)
            if !info.isOwner {
                Text(L10n.tr("settings.server.logs.write.owner.only"))
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
            }
            if let error = info.levelError {
                NoticeBanner(text: SettingsServerWords.errorLine(error))
            }
        } header: {
            Text(L10n.tr("settings.server.logs.write.title"))
                .textCase(nil)
        } footer: {
            Text(L10n.tr("settings.server.logs.write.hint"))
        }
    }
}
