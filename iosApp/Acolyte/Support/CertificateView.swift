import SwiftUI

struct CertificateView: View {
    let info: CertificateDetails
    let trust: () -> Void
    let decline: () -> Void
    let forget: () -> Void
    @State private var confirmingForget = false

    var body: some View {
        let text = CertificateText(info)
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: Theme.Spacing.large) {
                    Text(text.message)
                        .font(.body)
                    ForEach(text.warnings, id: \.self) { warning in
                        FormHint(text: warning, failed: true)
                    }
                    ForEach(text.rows) { row in
                        VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                            Text(row.label)
                                .font(.footnote)
                                .foregroundStyle(Theme.textMuted)
                            Text(row.value)
                                .font(row.monospaced ? .system(.callout, design: .monospaced) : .callout)
                                .textSelection(.enabled)
                        }
                        .accessibilityElement(children: .combine)
                    }
                    actions(text)
                }
                .padding(Theme.Spacing.xLarge)
            }
            .background(Theme.background)
            .navigationTitle(text.title)
            .navigationBarTitleDisplayMode(.inline)
        }
        .interactiveDismissDisabled()
        .alert(text.forgetPrompt?.title ?? "", isPresented: $confirmingForget, presenting: text.forgetPrompt) { prompt in
            Button(prompt.confirm, role: .destructive, action: forget)
            Button(prompt.cancel, role: .cancel) {}
        } message: { prompt in
            Text(prompt.message)
        }
    }
}

extension CertificateView {
    @ViewBuilder
    fileprivate func actions(_ text: CertificateText) -> some View {
        if text.declineFirst {
            FormPrimaryButton(title: text.decline, busy: false, enabled: true, action: decline)
            if let title = text.forget {
                Button(title, role: .destructive) { confirmingForget = true }
                    .frame(maxWidth: .infinity)
            }
            if let title = text.trust {
                Button(title, action: trust)
                    .frame(maxWidth: .infinity)
            }
        } else {
            if let title = text.trust {
                FormPrimaryButton(title: title, busy: false, enabled: true, action: trust)
            }
            Button(text.decline, action: decline)
                .frame(maxWidth: .infinity)
        }
    }
}
