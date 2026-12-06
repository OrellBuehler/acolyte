import SwiftUI

struct TVCertificateView: View {
    let info: CertificateDetails
    let trust: () -> Void
    let decline: () -> Void
    let forget: () -> Void

    var body: some View {
        let text = CertificateText(info)
        VStack(alignment: .leading, spacing: 32) {
            Text(text.title)
                .font(.title2.bold())
                .foregroundStyle(Theme.text)
            ScrollView {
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
                                    .lineLimit(4)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            HStack(spacing: 24) {
                TVActionButton(title: text.decline, prominent: text.declineFirst, action: decline)
                if let title = text.forget {
                    TVActionButton(title: title, action: forget)
                }
                if let title = text.trust {
                    TVActionButton(title: title, prominent: !text.declineFirst, action: trust)
                }
            }
        }
        .padding(60)
        .background(Theme.background)
    }
}
