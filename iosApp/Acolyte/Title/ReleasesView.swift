import SwiftUI

struct ReleasesView: View {
    let store: ReleasesStore
    let title: TitleStore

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
        .task { await store.driver.poll() }
        .onChange(of: store.info?.done ?? false) { _, done in
            guard done, let info = store.info else { return }
            if info.pickedId != nil {
                title.openAdd(after: store)
            } else {
                title.sheet = nil
            }
        }
    }

    private func content(_ info: ReleasesInfo) -> some View {
        List {
            Section {
                if info.check && !info.rules.isEmpty {
                    Picker(L10n.tr("title.pick.rules"), selection: Binding(get: { info.rulesId }, set: { store.driver.setRules($0) })) {
                        ForEach(info.rules) { Text($0.name).tag($0.id) }
                    }
                }
                if info.wholeShow { Text(L10n.tr("title.releases.whole.show")).font(.footnote) }
                Picker(L10n.tr("title.releases.good"), selection: Binding(get: { info.allTab }, set: { store.driver.setAllTab($0) })) {
                    Text(L10n.tr("title.releases.good")).tag(false)
                    Text(L10n.format("title.releases.all", info.total)).tag(true)
                }
                .pickerStyle(.segmented)
                if !info.wholeShow {
                    Button {
                        store.run { await $0.search() }
                    } label: {
                        HStack {
                            if info.running { ProgressView() }
                            Text(info.running ? L10n.tr("title.searching") : (info.total > 0 ? L10n.tr("title.search.again") : L10n.tr("title.search.now")))
                        }
                    }
                    .disabled(!info.canSearch)
                    if info.canSearchWords {
                        if info.wordsOpen {
                            wordsField(info)
                        } else {
                            Button(L10n.tr("title.release.other.words")) { store.driver.openWords() }
                        }
                    }
                }
                if let error = info.load.error { NoticeBanner(text: error.localized) }
                if info.rulesChanged { NoticeBanner(text: L10n.tr("title.releases.rules.changed")) }
                if info.running { Text(L10n.tr("title.releases.asking")).font(.footnote) }
            }
            if info.allCount > 0 || info.filtering { tools(info) }
            Section {
                if info.load.phase == .loading {
                    ProgressView()
                } else if info.empty != ReleaseEmptyKind.none {
                    emptyView(info)
                } else {
                    ForEach(info.shown) { ReleaseRow(release: $0, info: info, store: store) }
                }
                if info.canShowMore {
                    Button(L10n.format("title.releases.more", info.allCount, info.total)) { store.run { await $0.showMore() } }
                }
            }
        }
        .navigationTitle(info.check ? L10n.tr("title.check.releases") : L10n.tr("title.choose.release"))
        .navigationBarTitleDisplayMode(.inline)
        .overlay { FeedbackToast(feedback: info.feedback) }
    }

    private func tools(_ info: ReleasesInfo) -> some View {
        Section {
            Picker(L10n.tr("title.sort"), selection: Binding(get: { info.sort }, set: { store.driver.setSort($0) })) {
                Text(L10n.tr("title.sort.best")).tag(ReleaseSortKind.best)
                Text(L10n.tr("title.sort.points")).tag(ReleaseSortKind.points)
                Text(L10n.tr("title.sort.quality")).tag(ReleaseSortKind.quality)
                Text(L10n.tr("title.sort.size")).tag(ReleaseSortKind.size)
                Text(L10n.tr("title.sort.seeders")).tag(ReleaseSortKind.seeders)
                Text(L10n.tr("title.sort.age")).tag(ReleaseSortKind.age)
            }
            if info.resolutions.count > 1 {
                Picker(L10n.tr("title.quality"), selection: Binding(get: { info.resolution }, set: { store.driver.setResolution($0) })) {
                    Text(L10n.tr("title.any")).tag(0)
                    ForEach(info.resolutions, id: \.self) { Text($0 >= 2160 ? "4K" : "\($0)p").tag($0) }
                }
            }
            if info.sources.count > 1 {
                Picker(L10n.tr("title.source"), selection: Binding(get: { info.sourceId }, set: { id in store.run { await $0.setSource(id) } })) {
                    Text(L10n.tr("title.all.sources")).tag(Int64(0))
                    ForEach(info.sources) { Text($0.name).tag($0.id) }
                }
            }
            if !info.languages.isEmpty {
                Picker(L10n.tr("title.language"), selection: Binding(get: { info.language }, set: { store.driver.setLanguage($0) })) {
                    Text(L10n.tr("title.all.languages")).tag("")
                    ForEach(info.languages, id: \.self) { Text($0.uppercased()).tag($0) }
                }
            }
            TextField(L10n.tr("title.filter.name"), text: Binding(get: { info.query }, set: { store.driver.setQuery($0) }))
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
        }
    }

    private func wordsField(_ info: ReleasesInfo) -> some View {
        let invalid = !info.wordsOk && !info.words.allSatisfy(\.isWhitespace)
        return HStack {
            TextField(L10n.tr("title.release.words.label"), text: Binding(get: { info.words }, set: { store.driver.setWords($0) }))
                .foregroundStyle(invalid ? Theme.failText : Theme.text)
                .submitLabel(.search)
                .onSubmit {
                    if info.canSearch { store.run { await $0.search() } }
                }
            Button {
                store.driver.closeWords()
            } label: {
                Image(systemName: "xmark.circle.fill").foregroundStyle(Theme.textFaint)
            }
            .buttonStyle(.borderless)
            .accessibilityLabel(L10n.tr("title.release.words.close"))
        }
    }

    @ViewBuilder
    private func emptyView(_ info: ReleasesInfo) -> some View {
        let when = info.lastSearchAt.map { Format.relative($0) } ?? ""
        switch info.empty {
        case .nosearch:
            empty(L10n.tr("title.releases.no.search"), info.check ? L10n.tr("title.releases.no.search.check") : L10n.tr("title.releases.no.search.hint"))
        case .nothingfound:
            empty(L10n.tr("title.releases.nothing"), L10n.format("title.releases.nothing.hint", when))
        case .dropped:
            empty(
                L10n.tr("title.releases.dropped"),
                L10n.format("title.releases.dropped.hint", when, info.droppedSources.joined(separator: ", "), info.dropped)
            )
        case .failed:
            empty(L10n.tr("title.releases.failed"), L10n.format("title.releases.failed.hint", when))
        case .nogood:
            Text(L10n.tr("title.releases.no.good")).font(.headline)
            Button(L10n.format("title.releases.show.hidden", info.allCount - info.goodCount)) { store.driver.setAllTab(true) }
        case .nomatch:
            Text(L10n.tr("title.releases.no.match")).font(.headline)
            Button(L10n.tr("title.clear.filters")) { store.run { await $0.clearFilters() } }
        case ReleaseEmptyKind.none:
            EmptyView()
        }
    }

    private func empty(_ title: String, _ body: String) -> some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
            Text(title).font(.headline)
            Text(body).font(.callout).foregroundStyle(Theme.textMuted)
        }
    }
}

private struct ReleaseRow: View {
    let release: ReleaseInfo
    let info: ReleasesInfo
    let store: ReleasesStore
    @State private var all = false
    @Environment(\.openURL) private var openURL

    var body: some View {
        let sent = info.sent.contains(release.id)
        let armed = info.armed.contains(release.id)
        VStack(alignment: .leading, spacing: Theme.Spacing.xSmall) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: Theme.Spacing.xSmall) {
                    StatusChip(text: TitleText.verdict(release.verdict), tone: release.verdictTone)
                    if release.recommended { StatusChip(text: L10n.tr("title.recommended"), tone: .ok) }
                    ForEach(release.tags, id: \.self) { StatusChip(text: $0, tone: .idle) }
                }
            }
            if release.infoURL.hasPrefix("http"), let url = URL(string: release.infoURL) {
                Button(release.name) { openURL(url) }.font(.subheadline.weight(.semibold))
            } else {
                Text(release.name).font(.subheadline.weight(.semibold))
            }
            Text(facts)
                .font(.footnote)
                .foregroundStyle((release.seeders ?? 5) < 5 && release.protocolName == "torrent" ? Theme.failText : Theme.textMuted)
            if release.canListFiles {
                filesButton
                if info.filesOpen == release.id {
                    ReleaseFilesList(entry: info.filesOf(release.id), onRetry: retryFiles)
                }
            }
            ForEach(Array((all ? release.reasons : Array(release.keyReasons.prefix(2))).enumerated()), id: \.offset) { _, reason in
                Text("· " + reason).font(.footnote).lineLimit(3)
            }
            if release.reasons.count > 2 {
                Button(all ? L10n.tr("title.fewer.reasons") : L10n.format("title.all.reasons", release.reasons.count)) { all.toggle() }
                    .font(.footnote)
                    .buttonStyle(.borderless)
            }
            if armed { Text(L10n.tr("title.pick.anyway.warning")).font(.footnote).foregroundStyle(Theme.waitText) }
            HStack {
                if sent {
                    StatusChip(text: L10n.tr("title.sent"), tone: .info)
                } else {
                    Button(armed ? L10n.tr("title.pick.anyway") : L10n.tr("title.pick")) {
                        let id = release.id
                        store.run { await $0.pick(id) }
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(armed ? Theme.wait : Theme.accent)
                    .disabled(info.busy == release.id)
                }
                Spacer()
                if !info.check && release.state != "turned_down" {
                    Menu {
                        Button(L10n.tr("title.never.pick")) {
                            let id = release.id
                            store.run { await $0.turnDown(id, blockGroup: false) }
                        }
                        if !release.group.isEmpty {
                            Button(L10n.format("title.block.group", release.group)) {
                                let id = release.id
                                store.run { await $0.turnDown(id, blockGroup: true) }
                            }
                        }
                    } label: {
                        Image(systemName: "ellipsis.circle").accessibilityLabel(L10n.tr("title.more.actions"))
                    }
                }
            }
        }
        .padding(.vertical, Theme.Spacing.xSmall)
    }

    private var filesButton: some View {
        Button {
            let id = release.id
            store.run { await $0.toggleFiles(id) }
        } label: {
            HStack(spacing: Theme.Spacing.xSmall) {
                Text(release.fileCount > 0 ? L10n.plural("title.release.files", release.fileCount) : L10n.tr("title.release.files.show"))
                Image(systemName: info.filesOpen == release.id ? "chevron.up" : "chevron.down")
            }
        }
        .font(.footnote)
        .buttonStyle(.borderless)
    }

    private func retryFiles() {
        let id = release.id
        store.run { await $0.retryFiles(id) }
    }

    private var facts: String {
        var out = [TitleText.bytes(release.size)]
        if let seeders = release.seeders { out.append(L10n.plural("title.seeders", seeders)) }
        if !release.sourceName.isEmpty { out.append(release.sourceName) }
        if release.fileCount > 0 && !release.canListFiles { out.append(L10n.plural("title.release.files", release.fileCount)) }
        out.append(release.protocolName == "usenet" ? "Usenet" : L10n.tr("title.torrent"))
        if release.passed { out.append(L10n.plural("title.release.points", release.points)) }
        if let published = release.publishedAt {
            let days = Calendar.current.dateComponents([.day], from: published, to: Date()).day ?? 0
            if days <= 0 {
                out.append(L10n.tr("title.age.today"))
            } else if days < 60 {
                out.append(L10n.plural("title.age.days", days))
            } else if days < 730 {
                out.append(L10n.plural("title.age.months", days / 30))
            } else {
                out.append(L10n.plural("title.age.years", days / 365))
            }
        }
        return out.filter { !$0.isEmpty }.joined(separator: " · ")
    }
}

private struct ReleaseFilesList: View {
    let entry: ReleaseFilesInfo?
    let onRetry: @MainActor () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            rows
            if entry?.retryable == true {
                Button(L10n.tr("common.retry"), action: onRetry)
                    .font(.footnote)
                    .buttonStyle(.borderless)
            }
        }
    }

    @ViewBuilder
    private var rows: some View {
        if let entry, entry.status != .loading {
            if entry.status == .failed {
                note(L10n.tr("title.release.files.none.unreadable"))
            } else if !entry.reason.isEmpty {
                note(reasonText(entry.reason))
            } else {
                ForEach(Array(entry.files.enumerated()), id: \.offset) { _, file in
                    HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.small) {
                        Text(file.path).font(.footnote).frame(maxWidth: .infinity, alignment: .leading)
                        Text(TitleText.bytes(file.size)).font(.footnote).foregroundStyle(Theme.textMuted)
                    }
                }
                if entry.total > entry.files.count {
                    note(L10n.format("title.release.files.more", entry.files.count, entry.total))
                }
            }
        } else {
            note(L10n.tr("title.release.files.loading"))
        }
    }

    private func note(_ text: String) -> some View {
        Text(text).font(.footnote).foregroundStyle(Theme.textMuted)
    }

    private func reasonText(_ reason: String) -> String {
        switch reason {
        case "old_server": L10n.format("common.needs.server", "1.4.13")
        case "check_gone": L10n.tr("title.release.files.none.gone")
        case "usenet": L10n.tr("title.release.files.none.usenet")
        case "magnet": L10n.tr("title.release.files.none.magnet")
        case "grab_limit": L10n.tr("title.release.files.none.grab.limit")
        case "key_changed": L10n.tr("title.release.files.none.key.changed")
        case "not_torrent": L10n.tr("title.release.files.none.not.torrent")
        default: L10n.tr("title.release.files.none.unreadable")
        }
    }
}
