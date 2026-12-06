import SwiftUI

struct CertificateView: View {
    let info: CertificateDetails
    let trust: () -> Void
    let decline: () -> Void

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
                    FormPrimaryButton(title: text.trust, busy: false, enabled: true, action: trust)
                    Button(text.decline, action: decline)
                        .frame(maxWidth: .infinity)
                        .padding(.bottom, Theme.Spacing.large)
                }
                .padding(Theme.Spacing.xLarge)
            }
            .background(Theme.background)
            .navigationTitle(text.title)
            .navigationBarTitleDisplayMode(.inline)
        }
        .interactiveDismissDisabled()
    }
}
