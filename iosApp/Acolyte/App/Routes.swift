import SwiftUI

enum TabID: Hashable {
    case section(SectionID)
    case more
}

struct SectionScreen: View {
    let section: SectionID
    let account: AccountInfo

    var body: some View {
        switch section {
        case .library:
            LibraryView(kind: nil)
        case .movies:
            LibraryView(kind: .movie)
        case .shows:
            LibraryView(kind: .show)
        case .stats:
            LibraryStatsView()
        case .home:
            HomeView(account: account)
        case .explore:
            ExploreView(account: account)
        case .search:
            SearchView(account: account)
        case .popular:
            PopularView(account: account)
        case .health:
            HealthView()
        case .settings:
            SettingsHomeView(account: account)
        case .requests:
            RequestsView(account: account)
        case .music:
            LibraryView(kind: .artist)
        case .account:
            AccountView(account: account)
        case .downloads:
            DownloadsView(show: "", open: "")
        case .calendar:
            CalendarView()
        case .history:
            HistoryView(titleId: 0, episodeId: 0)
        case .people:
            PeopleView()
        default:
            PlaceholderView(section: section)
        }
    }
}

@MainActor
@Observable
final class Router {
    var path = NavigationPath()
    var sheet: Route?

    func open(_ route: Route) {
        if route.isSheet {
            sheet = route
        } else {
            sheet = nil
            path.append(route)
        }
    }
}

struct OpenRouteAction: Sendable {
    let action: @MainActor @Sendable (Route) -> Void

    @MainActor
    func callAsFunction(_ route: Route) {
        action(route)
    }
}

extension EnvironmentValues {
    @Entry var openRoute = OpenRouteAction { _ in }
}

struct RoutedStack<Root: View>: View {
    let account: AccountInfo
    private let tabs: TabSelection
    @ViewBuilder var root: () -> Root
    @State private var router: Router
    @State private var navigator: Navigator

    init(account: AccountInfo, tabs: TabSelection, @ViewBuilder root: @escaping () -> Root) {
        self.account = account
        self.tabs = tabs
        self.root = root
        let router = Router()
        _router = State(initialValue: router)
        _navigator = State(initialValue: Navigator(account: account, router: router, tabs: tabs))
    }

    var body: some View {
        let current = router
        let open = OpenRouteAction { current.open($0) }
        NavigationStack(path: $router.path) {
            root()
                .navigationDestination(for: SectionID.self) { SectionScreen(section: $0, account: account) }
                .navigationDestination(for: Route.self) { RouteScreen(route: $0, account: account) }
        }
        .environment(\.openRoute, open)
        .environment(navigator)
        .task {
            if let section = tabs.takePending() { navigator.open(section) }
        }
        #if DEBUG
        .task { ScreenshotLaunch.open(navigator) }
        #endif
        .sheet(item: $router.sheet) { route in
            RouteScreen(route: route, account: account)
                .environment(\.openRoute, open)
                .environment(navigator)
        }
    }
}

struct RouteScreen: View {
    let route: Route
    var account: AccountInfo?
    @Environment(Navigator.self) private var navigator

    private var resolved: AccountInfo { account ?? navigator.account }

    var body: some View {
        switch route {
        case let .title(kind, tmdb):
            TitleView(kind: kind, tmdb: tmdb, libraryId: 0)
        case let .libraryTitle(id, kind, tmdb):
            TitleView(kind: kind, tmdb: tmdb, libraryId: id)
        case let .person(id):
            PersonView(id: id, account: resolved)
        case let .collection(id):
            SeriesView(id: id)
        case .libraryTools:
            LibraryToolsView()
        case let .libraryDeleted(titleId):
            LibraryDeletedView(titleId: titleId)
        case .libraryCopies:
            LibraryCopiesView()
        case let .libraryReleases(turnedDown):
            LibraryReleasesView(turnedDown: turnedDown)
        case .librarySubtitles:
            LibrarySubtitlesView()
        case .libraryRename:
            LibraryRenameView()
        case .libraryImport:
            LibraryImportView()
        case let .libraryImportFiles(path):
            LibraryFilesView(path: path)
        case .settingsLibraryFolders:
            LibraryFoldersView()
        case .settingsSources:
            SettingsSourcesView(account: resolved)
        case let .settingsSourceHealth(id):
            SettingsSourceHealthView(id: id, account: resolved)
        case .settingsDownloaders:
            SettingsDownloadersView(account: resolved)
        case .settingsPickRules:
            SettingsPickRulesView(account: resolved)
        case let .settingsPickRuleEdit(id, from):
            SettingsPickRuleEditView(id: id, from: from, account: resolved)
        case .settingsNaming:
            SettingsNamingView(account: resolved)
        case .settingsSubtitles:
            SettingsSubtitlesView(account: resolved)
        case .settingsSearch:
            SettingsSearchView(account: resolved)
        case .settingsMove:
            SettingsMoveView(account: resolved)
        case let .libraryTab(id, kind, tmdb):
            TitleView(kind: kind, tmdb: tmdb, libraryId: id, openLibrary: true)
        case let .downloads(show, open):
            DownloadsView(show: show, open: open)
        case let .history(titleId, episodeId):
            HistoryView(titleId: titleId, episodeId: episodeId)
        case let .ask(kind, tmdb, fourK):
            AskSheetView(kind: kind, tmdb: tmdb, fourK: fourK)
        case let .askMusic(artist, name, album, edition):
            AskMusicView(artist: artist, name: name, album: album, edition: edition)
        case let .addShowRef(ref, source, name):
            AddShowRefView(ref: ref, source: source, name: name)
        case let .askShowRef(ref, source):
            AskShowRefView(ref: ref, source: source)
        case .reports:
            ReportsView()
        case let .reportProblem(titleId, name, season, itemId, albumId, versionId):
            ReportProblemView(titleId: titleId, name: name, season: season, itemId: itemId, albumId: albumId, versionId: versionId)
        case .settingsRequests:
            RequestRulesView()
        case .settingsOutsideLists:
            OutsideListsView()
        case .settingsNeverAdd:
            NeverAddView()
        case .settingsSignIn:
            SettingsSignInView()
        case .settingsApi:
            SettingsApiView()
        case .settingsAi:
            SettingsAiView()
        case .settingsRemoteAccess:
            SettingsRemoteAccessView()
        case .settingsAppearance:
            SettingsAppearanceView()
        case .settingsTitleDefaults:
            SettingsTitleDefaultsView()
        case .settingsMetadata:
            SettingsMetadataView()
        case .settingsAlerts:
            SettingsAlertsView()
        case .settingsBackups:
            SettingsBackupsView()
        case .settingsLogs:
            SettingsLogsView()
        case .settingsHealth:
            SettingsHealthView()
        case .settingsParts:
            SettingsPartsView()
        case .settingsThisApp:
            SettingsThisAppView()
        case .settingsDanger:
            SettingsDangerView()
        case .settingsSchedules:
            SettingsSchedulesView()
        case .settingsMediaServers:
            SettingsMediaServersView()
        case let .genre(type, genre):
            GenreView(type: type, genre: genre, account: resolved)
        case let .browse(link):
            BrowseView(link: link, account: resolved)
        case .hidden:
            HiddenView()
        case .exploreStats:
            ExploreStatsView()
        case let .musicArtist(mbid):
            MusicArtistView(mbid: mbid)
        case let .musicAlbum(mbid, artist):
            MusicAlbumView(mbid: mbid, artist: artist)
        case let .musicGenre(slug):
            MusicRowsView(kind: "genre", slug: slug, account: resolved)
        case let .musicPage(kind, slug):
            MusicRowsView(kind: kind, slug: slug, account: resolved)
        case let .musicLibraryArtist(titleId, tab):
            MusicLibraryArtistView(titleId: titleId, tab: tab, account: resolved)
        case let .musicLibraryAlbum(titleId, albumId):
            MusicLibraryAlbumView(titleId: titleId, albumId: albumId)
        case let .musicAdd(mbid, name):
            MusicAddView(mbid: mbid, name: name)
        case .settingsMusic:
            MusicSettingsView()
        case .settingsCleanupRules:
            CleanupRulesView()
        case .leavingSoon:
            LeavingSoonView()
        case .settingsStorage:
            SettingsStorageView()
        case .settingsStorageGroups:
            SettingsStorageGroupsView()
        }
    }
}

struct PlaceholderView: View {
    let section: SectionID

    var body: some View {
        EmptyStateView(title: L10n.tr("placeholder.title"), message: L10n.tr("placeholder.message"), systemImage: section.symbol)
            .navigationTitle(section.title)
    }
}
