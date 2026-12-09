import SwiftUI

struct SettingsCopiesButton: View {
    let busy: Bool
    let action: () -> Void

    var body: some View {
        Button(L10n.tr("settings.copies.expected"), action: action)
            .buttonStyle(.bordered)
            .controlSize(.small)
            .disabled(busy)
    }
}

struct SettingsCopiesNote: View {
    let done: Bool
    let error: ErrorInfo?
    let undo: () -> Void
    let dismiss: () -> Void

    private var text: String {
        if let error { return L10n.format("settings.copies.failed", error.localized) }
        return L10n.tr("settings.copies.done")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.small) {
            Text(text)
                .font(.callout)
                .foregroundStyle(Theme.text)
            HStack(spacing: Theme.Spacing.small) {
                if done && error == nil {
                    Button(L10n.tr("settings.copies.undo"), action: undo)
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                }
                Button(L10n.tr("settings.copies.dismiss"), action: dismiss)
                    .buttonStyle(.bordered)
                    .controlSize(.small)
            }
        }
    }
}
