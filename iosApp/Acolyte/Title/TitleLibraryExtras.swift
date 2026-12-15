import SwiftUI

struct CustomNameForm: View {
    let store: TitleStore
    @State private var name = ""
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let info = store.info
        Form {
            Section { Text(L10n.tr("titlepage.custom.name.hint")).font(.footnote) }
            Section {
                TextField(L10n.tr("titlepage.custom.name"), text: $name)
                Text(L10n.format("titlepage.custom.name.original", info.providerName)).font(.footnote).foregroundStyle(Theme.textMuted)
                Text(L10n.tr("titlepage.custom.name.rename.note")).font(.footnote).foregroundStyle(Theme.textMuted)
            }
            Section {
                Button(L10n.tr("title.save")) { save(name) }
                    .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty)
                if info.customName {
                    Button(L10n.tr("titlepage.custom.name.use.original")) { save(info.providerName) }
                }
            }
        }
        .navigationTitle(L10n.tr("titlepage.custom.name"))
        .onAppear { name = store.info.name }
    }

    private func save(_ value: String) {
        let text = value
        store.run { await $0.setCustomName(text) }
        dismiss()
    }
}

struct HeldBetterCardView: View {
    let info: TitleInfo
    let store: TitleStore

    var body: some View {
        LibraryCardView {
            Text(L10n.plural("titlepage.better.count", info.heldBetter.count)).font(.headline)
            Text(L10n.tr("titlepage.better.hint")).font(.footnote).foregroundStyle(Theme.textMuted)
            Button(L10n.tr("titlepage.better.title")) { store.open(.heldBetter) }
                .buttonStyle(.bordered)
        }
    }
}

struct HeldBetterSheet: View {
    let store: TitleStore
    @State private var forced: Set<Int64> = []
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let info = store.info
        List {
            ForEach(info.heldBetter) { copy in
                Section {
                    Text(copy.name).font(.subheadline.weight(.semibold))
                    if !copy.target.isEmpty {
                        Text(L10n.format("titlepage.better.for", copy.target)).font(.footnote).foregroundStyle(Theme.textMuted)
                    }
                    HStack(alignment: .top) {
                        Text("").frame(maxWidth: .infinity, alignment: .leading)
                        Text(L10n.tr("titlepage.better.current")).frame(maxWidth: .infinity, alignment: .leading)
                        Text(L10n.tr("titlepage.better.waiting")).frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .font(.footnote.weight(.semibold))
                    ForEach(copy.rows) { row in
                        HStack(alignment: .top) {
                            Text(Self.label(row.kind)).frame(maxWidth: .infinity, alignment: .leading)
                            Text(Self.value(row.was, bytes: row.wasBytes, size: row.kind == .size))
                                .foregroundStyle(Theme.textMuted)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Text(Self.value(row.now, bytes: row.nowBytes, size: row.kind == .size))
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .font(.footnote)
                    }
                    if forced.contains(copy.id) {
                        Text(L10n.tr("titlepage.better.warn")).font(.footnote).foregroundStyle(Theme.failText)
                    }
                    Button(forced.contains(copy.id) ? L10n.tr("titlepage.better.anyway") : L10n.tr("titlepage.better.replace")) {
                        replace(copy)
                    }
                    .disabled(info.busy == "held-\(copy.id)")
                }
            }
        }
        .navigationTitle(L10n.tr("titlepage.better.title"))
        .overlay { FeedbackToast(feedback: info.feedback) }
    }

    private func replace(_ copy: HeldBetterInfo) {
        let id = copy.id
        let force = forced.contains(id) || copy.needsForce
        let driver = store.driver
        Task {
            let sent = await driver.replaceWithHeld(id, force: force)
            if sent { dismiss() } else { forced.insert(id) }
        }
    }

    private static func value(_ text: String, bytes: Int64, size: Bool) -> String {
        let shown = size ? TitleText.bytes(bytes) : text
        return shown.isEmpty ? "—" : shown
    }

    private static func label(_ kind: HeldFactKindValue) -> String {
        switch kind {
        case .resolution: L10n.tr("titlepage.better.fact.resolution")
        case .source: L10n.tr("titlepage.better.fact.source")
        case .hdr: L10n.tr("titlepage.better.fact.hdr")
        case .audio: L10n.tr("titlepage.better.fact.audio")
        case .languages: L10n.tr("titlepage.better.fact.languages")
        case .group: L10n.tr("titlepage.better.fact.group")
        case .size: L10n.tr("titlepage.better.fact.size")
        case .points: L10n.tr("titlepage.better.fact.points")
        }
    }
}

struct SavedTrailerRowView: View {
    let info: TitleInfo
    let store: TitleStore

    var body: some View {
        if let row = info.trailerRow {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(L10n.tr("titlepage.trailer")).font(.subheadline.weight(.semibold))
                    Text(words(row)).font(.footnote).foregroundStyle(Theme.textMuted)
                }
                Spacer()
                if row.canDownload {
                    Button(row.again ? L10n.tr("titlepage.trailer.again") : L10n.tr("titlepage.trailer.download")) {
                        store.run { await $0.saveTrailer() }
                    }
                    .buttonStyle(.bordered)
                    .disabled(info.trailerAsking || row.saving)
                }
            }
            .task(id: row.saving) {
                if row.saving { await store.driver.pollTrailer() }
            }
        }
    }

    private func words(_ row: TrailerRowInfo) -> String {
        switch row.word {
        case .saving: L10n.tr("titlepage.trailer.saving")
        case .saved: L10n.tr("titlepage.trailer.saved")
        case .savedat: L10n.format("titlepage.trailer.saved.at", "\(row.height)p")
        case .present: L10n.tr("titlepage.trailer.present")
        case .none: L10n.tr("titlepage.trailer.none")
        case .failed: L10n.tr("titlepage.trailer.failed")
        case .missing: L10n.tr("titlepage.trailer.missing")
        }
    }
}

struct VersionStopButtons: View {
    let version: TitleVersionInfo
    let store: TitleStore

    var body: some View {
        if !version.keepUpToDate && !version.lookOnly {
            Button(L10n.format("titlepage.version.keep", version.label)) {
                let id = version.id
                store.run { await $0.keepVersion(id) }
            }
        }
        if version.keepUpToDate {
            Button(L10n.format("titlepage.version.stop", version.label)) {
                store.openStopVersion(versionId: version.id, deleteFiles: false)
            }
        }
        if version.hasFiles && !version.lookOnly {
            Button(L10n.format("titlepage.version.stop.delete", version.label), role: .destructive) {
                store.openStopVersion(versionId: version.id, deleteFiles: true)
            }
        }
    }
}

struct VersionStopView: View {
    let store: VersionStopStore
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        Group {
            if let info = store.info {
                content(info)
            } else {
                ProgressView()
            }
        }
        .task { await store.watch() }
        .task { await store.driver.load() }
    }

    private func content(_ info: VersionStopInfo) -> some View {
        Form {
            if let error = info.planError { Section { NoticeBanner(text: error.localized) } }
            if info.loading { Section { ProgressView() } }
            if info.needsAcknowledge {
                Section {
                    Button(L10n.tr("titlepage.version.understand")) { store.run { await $0.acknowledge() } }
                }
            }
            if !info.blockedWhy.isEmpty {
                Section { Text(info.blockedWhy).foregroundStyle(Theme.failText) }
            }
            if !info.loading && !info.needsAcknowledge && info.blockedWhy.isEmpty && info.planError == nil {
                Section {
                    Text(message(info))
                    if info.deleteFiles && !info.stopOnly && info.staying > 0 {
                        Text(L10n.format("titlepage.version.files.stay", info.staying)).font(.footnote)
                    }
                }
            }
            Section {
                Button(role: info.deleteFiles && !info.stopOnly ? .destructive : nil) {
                    store.run { await $0.apply() }
                } label: {
                    Text(info.deleteFiles && !info.stopOnly ? L10n.tr("titlepage.version.delete.yes") : L10n.tr("titlepage.version.stop.yes"))
                }
                .disabled(!info.ready)
            }
        }
        .navigationTitle(L10n.format(info.deleteFiles ? "titlepage.version.stop.delete" : "titlepage.version.stop", info.label))
        .onChange(of: info.done) { _, done in
            if done { dismiss() }
        }
        .overlay { FeedbackToast(feedback: info.feedback) }
    }

    private func message(_ info: VersionStopInfo) -> String {
        if !info.deleteFiles || info.stopOnly { return L10n.format("titlepage.version.stop.confirm", info.label) }
        if info.forGood { return L10n.format("titlepage.version.for.good.confirm", info.label, info.files) }
        return L10n.format("titlepage.version.delete.confirm", info.label, info.files)
    }
}
