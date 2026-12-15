import Observation
import SwiftUI

@MainActor
@Observable
final class TVLibraryStore {
    private(set) var info: LibraryInfo = .initial

    @ObservationIgnored private var cachedDriver: LibraryDriver?

    private var driver: LibraryDriver {
        if let cachedDriver { return cachedDriver }
        let made = SDKClient.shared.makeLibrary(kind: nil)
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

    func refresh() async {
        await driver.refresh()
    }

    func followLive() async {
        await driver.followLive()
    }

    func setKind(_ kind: LibraryKindID) {
        driver.setKind(kind)
    }

    func setSort(_ sort: LibrarySortID) {
        driver.setSort(sort)
    }
}

enum TVLibraryText {
    static let sorts: [LibrarySortID] = [.added, .name, .year, .score]

    static func kind(_ kind: LibraryKindID) -> String {
        kind == .show ? L10n.tr("library.kind.show") : L10n.tr("library.kind.movie")
    }

    static func sort(_ sort: LibrarySortID, selected: Bool, descending: Bool) -> String {
        let name: String =
            switch sort {
            case .name: L10n.tr("library.sort.name")
            case .year: L10n.tr("library.sort.year")
            case .score: L10n.tr("library.sort.score")
            default: L10n.tr("library.sort.added")
            }
        guard selected else { return name }
        return name + (descending ? " ↓" : " ↑")
    }
}

struct TVLibraryView: View {
    let account: AccountInfo
    @State private var store = TVLibraryStore()
    @Environment(TVNavigator.self) private var navigator

    var body: some View {
        let info = store.info
        let items = info.items.filter(\.canOpen)
        ZStack {
            Theme.background.ignoresSafeArea()
            TVStatusContent(load: info.load, isEmpty: info.isEmpty, reload: { await store.refresh() }) {
                TVEmptyView(message: L10n.tr("library.empty.message"), systemImage: "books.vertical")
            } content: {
                TVAmbientPage(lookup: lookup(items)) { focus in
                    header(info)
                    grid(items, focus: focus)
                }
            }
        }
        .task { await store.watch() }
        .task { await store.load() }
        .task { await store.followLive() }
    }

    private func header(_ info: LibraryInfo) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if info.kinds.count > 1 {
                TVChipRow {
                    ForEach(info.kinds, id: \.self) { kind in
                        TVChip(title: TVLibraryText.kind(kind), selected: kind == info.kind) { store.setKind(kind) }
                    }
                }
            }
            TVChipRow {
                ForEach(TVLibraryText.sorts.filter { info.sorts.contains($0) }, id: \.self) { sort in
                    let selected = sort == info.sort
                    TVChip(title: TVLibraryText.sort(sort, selected: selected, descending: info.descending), selected: selected) {
                        store.setSort(sort)
                    }
                }
            }
            if let error = info.load.error {
                TVNoticeBanner(text: error.localized)
            }
        }
    }

    private func grid(_ items: [LibraryItemInfo], focus: FocusState<String?>.Binding) -> some View {
        LazyVGrid(
            columns: Array(repeating: GridItem(.fixed(Theme.TV.posterWidth), spacing: Theme.TV.gutter, alignment: .top), count: 6),
            alignment: .leading,
            spacing: Theme.TV.gutter
        ) {
            ForEach(items) { item in
                TVPosterCard(
                    title: item.name,
                    subtitle: item.year > 0 ? String(item.year) : nil,
                    image: item.poster,
                    progress: progress(item),
                    focus: TVFocusKey(binding: focus, id: focusId(item))
                ) {
                    navigator.open(.libraryTitle(id: item.id, kind: item.kind.rawValue, tmdb: item.tmdb))
                }
            }
        }
        .padding(.vertical, Theme.TV.focusPad)
        .focusSection()
    }

    private func progress(_ item: LibraryItemInfo) -> Double? {
        item.kind != .movie && item.total > 1 ? item.share : nil
    }

    private func focusId(_ item: LibraryItemInfo) -> String {
        TVFocusKey.id(row: "library", card: String(item.id))
    }

    private func lookup(_ items: [LibraryItemInfo]) -> [String: String?] {
        var result: [String: String?] = [:]
        for item in items {
            result[focusId(item)] = item.poster
        }
        return result
    }
}
