import SwiftUI

struct SaveToDeviceView: View {
    let titleId: Int64
    let fileId: Int64
    let fileName: String

    @Environment(\.openURL) private var openURL

    var body: some View {
        let store = FileSaveStore.shared
        let job = store.jobs[fileId]
        VStack(alignment: .leading, spacing: Theme.Spacing.small) {
            switch job?.phase {
            case .preparing:
                Text(L10n.tr("title.save.starting")).font(.footnote).foregroundStyle(Theme.textMuted)
            case .running:
                running(job)
            case .done:
                saved(store.savedURL(fileName))
            case .failed:
                if let error = job?.error { NoticeBanner(text: error.localized) }
                saveButton
            case nil:
                if let url = store.savedURL(fileName) { saved(url) } else { saveButton }
            }
        }
    }

    private var saveButton: some View {
        Button {
            Task { await FileSaveStore.shared.start(titleId: titleId, fileId: fileId, fileName: fileName) }
        } label: {
            Label(L10n.tr("title.save.to.device"), systemImage: "arrow.down.circle")
        }
        .buttonStyle(.bordered)
    }

    @ViewBuilder
    private func running(_ job: SaveJob?) -> some View {
        let received = job?.received ?? 0
        let total = job?.total ?? 0
        if total > 0 {
            ProgressView(value: Double(received), total: Double(total)).tint(Theme.accent)
            Text(L10n.format("title.save.progress", TitleText.bytes(received), TitleText.bytes(total)))
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
        } else {
            ProgressView().tint(Theme.accent)
        }
        Button(L10n.tr("common.cancel"), role: .cancel) { FileSaveStore.shared.cancel(fileId: fileId) }
    }

    @ViewBuilder
    private func saved(_ url: URL?) -> some View {
        Text(L10n.format("title.save.saved", FileSaveStore.shared.fileName(fileName))).font(.footnote).foregroundStyle(Theme.textMuted)
        if let url {
            HStack {
                ShareLink(item: url) { Label(L10n.tr("title.save.share"), systemImage: "square.and.arrow.up") }
                Button(L10n.tr("title.save.show.in.files")) { showInFiles() }
            }
            .buttonStyle(.bordered)
        }
    }

    private func showInFiles() {
        let path = FileSaveStore.documents.path.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? FileSaveStore.documents.path
        if let url = URL(string: "shareddocuments://" + path) { openURL(url) }
    }
}

struct SaveRowButton: View {
    let titleId: Int64
    let fileId: Int64
    let fileName: String

    var body: some View {
        let store = FileSaveStore.shared
        let job = store.jobs[fileId]
        let busy = job?.phase == .preparing || job?.phase == .running
        Button {
            Task { await store.start(titleId: titleId, fileId: fileId, fileName: fileName) }
        } label: {
            Image(systemName: symbol(job, saved: store.savedURL(fileName) != nil)).frame(width: 32, height: 32)
        }
        .buttonStyle(.plain)
        .disabled(busy)
        .accessibilityLabel(L10n.tr("title.save.to.device"))
    }

    private func symbol(_ job: SaveJob?, saved: Bool) -> String {
        switch job?.phase {
        case .preparing, .running: "arrow.down.circle.dotted"
        case .done: "checkmark.circle"
        case .failed: "exclamationmark.circle"
        case nil: saved ? "checkmark.circle" : "arrow.down.circle"
        }
    }
}
