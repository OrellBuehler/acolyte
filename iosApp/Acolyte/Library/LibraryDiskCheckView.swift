import SwiftUI

@MainActor
@Observable
final class LibraryDiskCheckStore {
    private(set) var info: DiskCheckInfo = .initial

    private let folderId: Int64
    private let name: String

    @ObservationIgnored private var cachedDriver: LibraryDiskCheckDriver?

    init(folderId: Int64, name: String) {
        self.folderId = folderId
        self.name = name
    }

    private var driver: LibraryDiskCheckDriver {
        if let cachedDriver { return cachedDriver }
        let made = SDKClient.shared.makeLibraryDiskCheck(folderId: folderId, name: name)
        cachedDriver = made
        return made
    }

    func watch() async {
        await driver.watch { [weak self] value in
            self?.info = value
        }
    }

    func load() async {
        await driver.load()
    }

    func refresh() {
        let driver = self.driver
        Task { await driver.refresh() }
    }

    func markMissing() {
        let driver = self.driver
        Task { await driver.markMissing() }
    }

    func markFound() {
        let driver = self.driver
        Task { await driver.markFound() }
    }

    func lookAgain() {
        let driver = self.driver
        Task { await driver.lookAgain() }
    }

    func removePicked() {
        let driver = self.driver
        Task { await driver.removePicked() }
    }

    func toggleTitle(_ id: Int64) {
        driver.toggleTitle(id)
    }

    func confirmMounted(_ confirmed: Bool) {
        driver.confirmMounted(confirmed)
    }

    func pickAllTitles() {
        driver.pickAllTitles()
    }

    func dismissNotice(_ seq: Int) {
        driver.dismissNotice(seq)
    }
}

struct LibraryDiskCheckSheet: View {
    let name: String
    @State private var store: LibraryDiskCheckStore
    @State private var confirmRemove = false
    @State private var confirmLook = false
    @Environment(\.dismiss) private var dismiss

    init(folderId: Int64, name: String) {
        self.name = name
        _store = State(initialValue: LibraryDiskCheckStore(folderId: folderId, name: name))
    }

    private var info: DiskCheckInfo { store.info }

    private var blocked: Bool { info.atRisk && !info.mountedConfirmed }

    var body: some View {
        NavigationStack {
            List {
                headSection
                stateSections
                refreshSection
                noticeSection
            }
            .scrollContentBackground(.hidden)
            .background(Theme.background)
            .navigationTitle(L10n.tr("library.disk.title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("library.close")) { dismiss() }
                }
            }
            .confirmationDialog(L10n.tr("library.disk.remove.title"), isPresented: $confirmRemove, titleVisibility: .visible) {
                Button(L10n.tr("library.disk.remove"), role: .destructive) {
                    store.removePicked()
                }
                Button(L10n.tr("library.cancel"), role: .cancel) {}
            } message: {
                Text(L10n.tr("library.disk.remove.text"))
            }
            .alert(L10n.tr("library.disk.look.again"), isPresented: $confirmLook) {
                Button(L10n.tr("library.disk.look.again")) {
                    store.lookAgain()
                }
                Button(L10n.tr("library.cancel"), role: .cancel) {}
            } message: {
                Text(L10n.tr("library.disk.look.again.text"))
            }
            .task { await store.watch() }
            .task { await store.load() }
        }
        .presentationDetents([.medium, .large])
    }

    private var headSection: some View {
        Section {
            Text(verbatim: name)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(Theme.text)
            muted(L10n.tr("library.disk.about"))
        }
    }

    @ViewBuilder
    private var stateSections: some View {
        if info.load.phase != .ready, info.load.error == nil {
            Section {
                HStack(spacing: Theme.Spacing.small) {
                    ProgressView()
                    Text(L10n.tr("library.disk.checking"))
                        .foregroundStyle(Theme.textMuted)
                }
            }
        } else if let error = info.load.error, !info.loaded {
            Section {
                NoticeBanner(text: LibraryText.error(error))
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
            }
        } else if info.unreadable {
            Section {
                muted(L10n.tr("library.disk.unreadable"))
            }
        } else {
            report
        }
    }

    @ViewBuilder
    private var report: some View {
        Section {
            muted(L10n.format("library.disk.checked", info.checked))
            if info.unread > 0 {
                muted(L10n.format("library.disk.unread", info.unread))
            }
            if info.noFiles > 0 {
                muted(L10n.format("library.disk.no.files", info.noFiles))
            }
            if info.isClean {
                Text(L10n.tr("library.disk.clean"))
            }
        }
        if !info.isClean {
            if info.asksMounted {
                riskSection
            }
            if !info.gone.isEmpty {
                goneSection
            }
            if !info.back.isEmpty {
                backSection
            }
            if !info.stillMissing.isEmpty || info.stillLeft > 0 {
                stillSection
            }
            if !info.titles.isEmpty {
                titlesSection
            }
        }
    }

    private var riskSection: some View {
        Section {
            Text(info.empty ? L10n.tr("library.disk.empty") : L10n.tr("library.disk.mostly.gone"))
                .foregroundStyle(Theme.failText)
            Toggle(L10n.tr("library.disk.mounted"), isOn: Binding(get: { info.mountedConfirmed }, set: { store.confirmMounted($0) }))
                .tint(Theme.accent)
        }
    }

    private var goneSection: some View {
        Section {
            ForEach(info.gone) { row in
                fileLine(row)
            }
            if info.goneMore > 0 {
                muted(L10n.format("library.disk.more", info.goneMore))
            }
            Button(L10n.tr("library.disk.mark.missing")) {
                store.markMissing()
            }
            .disabled(info.busy || blocked)
        } header: {
            Text(L10n.tr("library.disk.gone.head"))
        }
    }

    private var backSection: some View {
        Section {
            ForEach(info.back) { row in
                fileLine(row)
            }
            if info.backMore > 0 {
                muted(L10n.format("library.disk.more", info.backMore))
            }
            Button(L10n.tr("library.disk.mark.found")) {
                store.markFound()
            }
            .disabled(info.busy)
        } header: {
            Text(L10n.tr("library.disk.back.head"))
        }
    }

    private var stillSection: some View {
        Section {
            ForEach(info.stillMissing) { row in
                fileLine(row)
            }
            if info.stillMissingMore > 0 {
                muted(L10n.format("library.disk.more", info.stillMissingMore))
            }
            if info.stillLeft > 0 {
                muted(L10n.format("library.disk.still.left", info.stillLeft))
            }
            if !info.stillMissing.isEmpty {
                Button(L10n.tr("library.disk.look.again")) {
                    confirmLook = true
                }
                .disabled(info.busy || info.stillBlocked)
            }
        } header: {
            Text(L10n.tr("library.disk.still.head"))
        }
    }

    private var titlesSection: some View {
        Section {
            ForEach(info.titles) { row in
                titleRow(row)
            }
            if info.titlesMore > 0 {
                muted(L10n.format("library.disk.more", info.titlesMore))
            }
            Button(L10n.tr("library.disk.remove"), role: .destructive) {
                confirmRemove = true
            }
            .disabled(info.busy || info.stillBlocked || info.picked.isEmpty)
        } header: {
            HStack {
                Text(L10n.tr("library.disk.titles.head"))
                Spacer(minLength: Theme.Spacing.small)
                Button(L10n.tr("library.disk.pick.all")) {
                    store.pickAllTitles()
                }
                .textCase(nil)
            }
        }
    }

    private var refreshSection: some View {
        Section {
            Button(L10n.tr("library.disk.refresh")) {
                store.refresh()
            }
            .disabled(info.busy)
        }
    }

    @ViewBuilder
    private var noticeSection: some View {
        if let notice = info.notice {
            Section {
                noticeLines(notice)
                Button(L10n.tr("library.close")) {
                    store.dismissNotice(notice.seq)
                }
            }
        }
    }

    @ViewBuilder
    private func noticeLines(_ notice: DiskNoticeInfo) -> some View {
        switch notice.kind {
        case .markedMissing:
            Text(L10n.plural("library.disk.marked.missing", notice.count))
        case .markedFound:
            Text(L10n.plural("library.disk.marked.found", notice.count))
        case .lookingAgain:
            Text(L10n.format("library.disk.looking.again", notice.count))
        case .removed:
            Text(L10n.plural("library.disk.removed", notice.count))
        case .failed:
            Text(L10n.tr("library.disk.failed"))
                .foregroundStyle(Theme.failText)
            if let error = notice.error {
                muted(LibraryText.error(error))
            }
        }
        if notice.skipped > 0 {
            muted(L10n.format("library.disk.skipped", notice.skipped))
        }
        if !notice.notRemoved.isEmpty {
            muted(L10n.format("library.disk.not.removed", notice.notRemoved.joined(separator: ", ")))
        }
    }

    private func muted(_ text: String) -> some View {
        Text(text)
            .font(.footnote)
            .foregroundStyle(Theme.textMuted)
    }

    private func fileLine(_ row: DiskRowInfo) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
            Text(verbatim: row.title)
                .font(.subheadline)
                .foregroundStyle(Theme.text)
                .lineLimit(1)
            Text(verbatim: row.path)
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
                .lineLimit(2)
        }
        .accessibilityElement(children: .combine)
    }

    private func titleRow(_ row: DiskTitleInfo) -> some View {
        let picked = info.picked.contains(row.id)
        return Button {
            store.toggleTitle(row.id)
        } label: {
            HStack(spacing: Theme.Spacing.medium) {
                Image(systemName: picked ? "checkmark.circle.fill" : "circle")
                    .font(.title3)
                    .foregroundStyle(picked ? Theme.accent : Theme.textFaint)
                VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
                    Text(verbatim: row.name)
                        .font(.subheadline)
                        .foregroundStyle(Theme.text)
                        .multilineTextAlignment(.leading)
                    muted(L10n.plural("library.stats.files.n", row.files))
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(picked ? .isSelected : [])
    }
}
