import SwiftUI

struct TVCertificateView: View {
    let info: CertificateDetails
    let trust: () -> Void
    let decline: () -> Void

    var body: some View {
        let text = CertificateText(info)
        ScrollView {
            VStack(alignment: .leading, spacing: 32) {
                Text(text.title)
                    .font(.title2.bold())
                    .foregroundStyle(Theme.text)
                HStack(alignment: .top, spacing: 60) {
                    VStack(alignment: .leading, spacing: 20) {
                        Text(text.message)
                            .font(.callout)
                            .foregroundStyle(Theme.textMuted)
                        ForEach(text.warnings, id: \.self) { warning in
                            Text(warning)
                                .font(.callout)
                                .foregroundStyle(Theme.failText)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    VStack(alignment: .leading, spacing: 14) {
                        ForEach(text.rows) { row in
                            VStack(alignment: .leading, spacing: 4) {
                                Text(row.label)
                                    .font(.caption)
                                    .foregroundStyle(Theme.textMuted)
                                Text(row.value)
                                    .font(row.monospaced ? .system(.callout, design: .monospaced) : .callout)
                                    .foregroundStyle(Theme.text)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                HStack(spacing: 24) {
                    TVActionButton(title: text.decline, action: decline)
                    TVActionButton(title: text.trust, prominent: true, action: trust)
                }
            }
            .padding(60)
        }
        .background(Theme.background)
    }
}
