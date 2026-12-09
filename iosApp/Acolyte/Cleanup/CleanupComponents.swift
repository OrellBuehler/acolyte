import SwiftUI

private struct CleanupNoticeModifier: ViewModifier {
    let notice: CleanupNoticeInfo?
    let dismiss: @MainActor (Int) -> Void

    func body(content: Content) -> some View {
        content
            .safeAreaInset(edge: .bottom) {
                if let notice {
                    NoteToast(text: CleanupText.notice(notice), undo: nil)
                        .onTapGesture { dismiss(notice.seq) }
                }
            }
            .animation(.smooth(duration: 0.24), value: notice?.seq)
            .task(id: notice?.seq) {
                guard let seq = notice?.seq else { return }
                try? await Task.sleep(for: .seconds(5))
                dismiss(seq)
            }
    }
}

extension View {
    func cleanupNotice(_ notice: CleanupNoticeInfo?, dismiss: @escaping @MainActor (Int) -> Void) -> some View {
        modifier(CleanupNoticeModifier(notice: notice, dismiss: dismiss))
    }
}

struct CleanupDaysField: View {
    var title = ""
    let text: String
    var suffix = ""
    let onChange: (String) -> Void
    @State private var value = ""

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
            if !title.isEmpty {
                Text(title)
            }
            HStack(spacing: Theme.Spacing.small) {
                TextField(L10n.tr("cleanup.days"), text: $value)
                    .keyboardType(.numberPad)
                    .textFieldStyle(.roundedBorder)
                    .frame(width: 84)
                if !suffix.isEmpty {
                    Text(suffix)
                        .foregroundStyle(Theme.textMuted)
                }
                Spacer(minLength: 0)
            }
        }
        .onAppear { value = text }
        .onChange(of: text) { _, new in if new != value { value = new } }
        .onChange(of: value) { _, new in if new != text { onChange(new) } }
    }
}
