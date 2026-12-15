package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.Need
import ch.orellbuehler.acolyte.api.SettingsKeysAddresses
import ch.orellbuehler.acolyte.api.deviceLanguage
import ch.orellbuehler.acolyte.api.model.DownloadRow
import ch.orellbuehler.acolyte.api.platformEngine
import ch.orellbuehler.acolyte.feature.account.AccountDevicesPresenter
import ch.orellbuehler.acolyte.feature.account.AccountImportPresenter
import ch.orellbuehler.acolyte.feature.account.AccountKeysPresenter
import ch.orellbuehler.acolyte.feature.account.AccountProfilePresenter
import ch.orellbuehler.acolyte.feature.account.AccountSecurityPresenter
import ch.orellbuehler.acolyte.feature.account.AccountWizardPresenter
import ch.orellbuehler.acolyte.feature.account.AiApprovalsPresenter
import ch.orellbuehler.acolyte.feature.account.AiConnectPresenter
import ch.orellbuehler.acolyte.feature.account.PeoplePresenter
import ch.orellbuehler.acolyte.feature.account.ReauthGate
import ch.orellbuehler.acolyte.feature.acquisition.AcquisitionPage
import ch.orellbuehler.acolyte.feature.acquisition.SettingsNamingPresenter
import ch.orellbuehler.acolyte.feature.acquisition.SettingsSearchPresenter
import ch.orellbuehler.acolyte.feature.acquisition.SettingsSubtitlePresenter
import ch.orellbuehler.acolyte.feature.acquisition.acquisitionPages
import ch.orellbuehler.acolyte.feature.acquisition.downloaders.SettingsDownloaderRulesPresenter
import ch.orellbuehler.acolyte.feature.acquisition.downloaders.SettingsDownloadersPresenter
import ch.orellbuehler.acolyte.feature.cleanup.CleanupRulesPresenter
import ch.orellbuehler.acolyte.feature.cleanup.LeavingSoonPresenter
import ch.orellbuehler.acolyte.feature.cleanup.TitleKeepPresenter
import ch.orellbuehler.acolyte.feature.discover.BrowseLink
import ch.orellbuehler.acolyte.feature.discover.BrowsePresenter
import ch.orellbuehler.acolyte.feature.discover.BrowseViewPresenter
import ch.orellbuehler.acolyte.feature.discover.CardKind
import ch.orellbuehler.acolyte.feature.discover.DiscoverPrefs
import ch.orellbuehler.acolyte.feature.discover.ExplorePresenter
import ch.orellbuehler.acolyte.feature.discover.ExploreStatsPresenter
import ch.orellbuehler.acolyte.feature.discover.ExploreType
import ch.orellbuehler.acolyte.feature.discover.GenrePresenter
import ch.orellbuehler.acolyte.feature.discover.HiddenPresenter
import ch.orellbuehler.acolyte.feature.discover.HideSheetPresenter
import ch.orellbuehler.acolyte.feature.discover.OwnedLibrary
import ch.orellbuehler.acolyte.feature.discover.PeopleBrowsePresenter
import ch.orellbuehler.acolyte.feature.discover.PersonPresenter
import ch.orellbuehler.acolyte.feature.discover.PopularPresenter
import ch.orellbuehler.acolyte.feature.discover.SearchPresenter
import ch.orellbuehler.acolyte.feature.discover.SeriesPresenter
import ch.orellbuehler.acolyte.feature.downloads.CalendarPresenter
import ch.orellbuehler.acolyte.feature.downloads.DownloadBadges
import ch.orellbuehler.acolyte.feature.downloads.DownloadDetailPresenter
import ch.orellbuehler.acolyte.feature.downloads.DownloadsPresenter
import ch.orellbuehler.acolyte.feature.downloads.HistoryPresenter
import ch.orellbuehler.acolyte.feature.health.HealthPresenter
import ch.orellbuehler.acolyte.feature.home.HomePresenter
import ch.orellbuehler.acolyte.feature.home.localToday
import ch.orellbuehler.acolyte.feature.library.LibraryCopiesPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryDeletedPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryDiskCheckPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryFilesPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryFoldersPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryImportPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryKind
import ch.orellbuehler.acolyte.feature.library.LibraryPrefs
import ch.orellbuehler.acolyte.feature.library.LibraryPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryReleasesPresenter
import ch.orellbuehler.acolyte.feature.library.LibraryRenamePresenter
import ch.orellbuehler.acolyte.feature.library.LibraryStatsPresenter
import ch.orellbuehler.acolyte.feature.library.LibrarySubtitlesPresenter
import ch.orellbuehler.acolyte.feature.move.SettingsMovePresenter
import ch.orellbuehler.acolyte.feature.music.MusicAccess
import ch.orellbuehler.acolyte.feature.music.MusicAddPresenter
import ch.orellbuehler.acolyte.feature.music.MusicAlbumPresenter
import ch.orellbuehler.acolyte.feature.music.MusicArtistPresenter
import ch.orellbuehler.acolyte.feature.music.MusicBrowsePresenter
import ch.orellbuehler.acolyte.feature.music.MusicLeftoversPresenter
import ch.orellbuehler.acolyte.feature.music.MusicLibraryAlbumPresenter
import ch.orellbuehler.acolyte.feature.music.MusicLibraryArtistPresenter
import ch.orellbuehler.acolyte.feature.music.MusicNewPresenter
import ch.orellbuehler.acolyte.feature.music.MusicRowsPresenter
import ch.orellbuehler.acolyte.feature.music.MusicSearchPresenter
import ch.orellbuehler.acolyte.feature.music.MusicSettingsPresenter
import ch.orellbuehler.acolyte.feature.music.MusicUnmatchedPresenter
import ch.orellbuehler.acolyte.feature.quality.SettingsPickRuleEditPresenter
import ch.orellbuehler.acolyte.feature.quality.SettingsPickRulesPresenter
import ch.orellbuehler.acolyte.feature.requests.AskMusicPresenter
import ch.orellbuehler.acolyte.feature.requests.AskPresenter
import ch.orellbuehler.acolyte.feature.requests.AskReviewPresenter
import ch.orellbuehler.acolyte.feature.requests.NeverAddPresenter
import ch.orellbuehler.acolyte.feature.requests.OutsideListsPresenter
import ch.orellbuehler.acolyte.feature.requests.ReportProblemPresenter
import ch.orellbuehler.acolyte.feature.requests.ReportsPresenter
import ch.orellbuehler.acolyte.feature.requests.RequestSettingsPresenter
import ch.orellbuehler.acolyte.feature.requests.RequestsInbox
import ch.orellbuehler.acolyte.feature.requests.RequestsPresenter
import ch.orellbuehler.acolyte.feature.settings.SettingsHomePresenter
import ch.orellbuehler.acolyte.feature.settings.controls.SettingsControlsDangerPresenter
import ch.orellbuehler.acolyte.feature.settings.controls.SettingsControlsPartsPresenter
import ch.orellbuehler.acolyte.feature.settings.controls.SettingsControlsSchedulesPresenter
import ch.orellbuehler.acolyte.feature.settings.controls.SettingsControlsThisAppPresenter
import ch.orellbuehler.acolyte.feature.settings.keys.SettingsAiPresenter
import ch.orellbuehler.acolyte.feature.settings.keys.SettingsApiPresenter
import ch.orellbuehler.acolyte.feature.settings.look.SettingsLookAppearancePresenter
import ch.orellbuehler.acolyte.feature.settings.look.SettingsLookDefaultsPresenter
import ch.orellbuehler.acolyte.feature.settings.look.SettingsLookMetadataPresenter
import ch.orellbuehler.acolyte.feature.settings.mediaservers.SettingsMediaServersPresenter
import ch.orellbuehler.acolyte.feature.settings.server.SettingsServerAlertsPresenter
import ch.orellbuehler.acolyte.feature.settings.server.SettingsServerBackupsPresenter
import ch.orellbuehler.acolyte.feature.settings.server.SettingsServerLogsPresenter
import ch.orellbuehler.acolyte.feature.settings.signin.SettingsSignInPresenter
import ch.orellbuehler.acolyte.feature.settings.status.SettingsHealthChecksPresenter
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageGroupsPresenter
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePresenter
import ch.orellbuehler.acolyte.feature.sources.SettingsBridgePresenter
import ch.orellbuehler.acolyte.feature.sources.SettingsSourceCheckPresenter
import ch.orellbuehler.acolyte.feature.sources.SettingsSourceHealthPresenter
import ch.orellbuehler.acolyte.feature.sources.SettingsSourcesPresenter
import ch.orellbuehler.acolyte.feature.title.AddTitlePresenter
import ch.orellbuehler.acolyte.feature.title.FileSaver
import ch.orellbuehler.acolyte.feature.title.RemovePresenter
import ch.orellbuehler.acolyte.feature.title.RenamePresenter
import ch.orellbuehler.acolyte.feature.title.TitleAccess
import ch.orellbuehler.acolyte.feature.title.TitlePresenter
import ch.orellbuehler.acolyte.image.Images
import ch.orellbuehler.acolyte.nav.LibraryTool
import ch.orellbuehler.acolyte.session.InviteFlow
import ch.orellbuehler.acolyte.session.InviteTarget
import ch.orellbuehler.acolyte.session.SecureStore
import ch.orellbuehler.acolyte.session.SessionManager
import ch.orellbuehler.acolyte.session.SignInFlow
import ch.orellbuehler.acolyte.tls.TlsTrust
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AcolyteSdk internal constructor(
    private val store: SecureStore,
    appVersion: String,
    engineFactory: () -> HttpClientEngine,
    scope: CoroutineScope,
    internal val trust: TlsTrust = TlsTrust(),
) {
    constructor(store: SecureStore, appVersion: String) : this(store, appVersion, TlsTrust())

    private constructor(store: SecureStore, appVersion: String, trust: TlsTrust) : this(
        store,
        appVersion,
        { platformEngine(trust) },
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
        trust,
    )

    val session: SessionManager = SessionManager(store, engineFactory, appVersion, scope, trust)

    fun acceptsCertificate(
        host: String,
        port: Int,
        certificate: ByteArray,
        deviceTrusted: Boolean,
    ): Boolean = trust.evaluate(host, port, certificate, deviceTrusted)

    val trustEpoch: Long get() = trust.epoch()

    val images: Images = Images { session.client }

    fun fileSaver(): FileSaver = FileSaver({ session.client }, images)

    fun signIn(appSignInDevice: String? = null): SignInFlow = SignInFlow(session, appSignInDevice?.trim()?.takeIf { it.isNotEmpty() })

    fun health(): HealthPresenter = HealthPresenter(session.api, { session.account })

    private val libraryPrefs = LibraryPrefs(store)

    fun library(kind: LibraryKind?): LibraryPresenter = LibraryPresenter(session.api, { session.account }, libraryPrefs, kind, reauthGate())

    fun libraryTools(): List<LibraryTool> = session.account?.libraryTools.orEmpty()

    fun acquisitionPages(): List<AcquisitionPage> = session.account?.acquisitionPages().orEmpty()

    fun libraryStats(): LibraryStatsPresenter = LibraryStatsPresenter(session.api) { session.account }

    fun libraryCopies(): LibraryCopiesPresenter = LibraryCopiesPresenter(session.api)

    fun libraryDeleted(titleId: Long): LibraryDeletedPresenter = LibraryDeletedPresenter(session.api, { session.account }, titleId)

    fun cleanupRules(): CleanupRulesPresenter = CleanupRulesPresenter(session.api) { session.account }

    fun leavingSoon(): LeavingSoonPresenter = LeavingSoonPresenter(session.api) { session.account }

    fun titleKeep(titleId: Long): TitleKeepPresenter = TitleKeepPresenter(session.api, { session.account }, titleId)

    fun libraryReleases(turnedDown: Boolean): LibraryReleasesPresenter = LibraryReleasesPresenter(session.api, turnedDown)

    fun librarySubtitles(): LibrarySubtitlesPresenter = LibrarySubtitlesPresenter(session.api)

    fun libraryRename(): LibraryRenamePresenter = LibraryRenamePresenter(session.api, { session.account })

    fun libraryRenameTitles(titleIds: List<Long>): LibraryRenamePresenter =
        LibraryRenamePresenter(session.api, { session.account }, titleIds)

    fun libraryImport(): LibraryImportPresenter =
        LibraryImportPresenter(session.api) { session.account?.libraryTools?.contains(LibraryTool.LIBRARY_FOLDERS) == true }

    fun libraryDiskCheck(
        folderId: Long,
        name: String,
    ): LibraryDiskCheckPresenter = LibraryDiskCheckPresenter(session.api, folderId, name)

    fun libraryFiles(path: String): LibraryFilesPresenter = LibraryFilesPresenter(session.api, { session.account }, path)

    fun libraryFolders(): LibraryFoldersPresenter =
        LibraryFoldersPresenter(
            session.api,
            { session.account },
            { password, code -> session.reauth(password, code) },
            { session.refresh() },
        )

    fun settingsMove(): SettingsMovePresenter = SettingsMovePresenter(session.api, { session.account }, reauthGate())

    fun title(
        kind: String,
        tmdb: String,
        libraryId: Long,
        openLibrary: Boolean,
    ): TitlePresenter = TitlePresenter(session.api, kind, tmdb, libraryId, openLibrary, session.account, deviceLanguage())

    private val requestsScope: CoroutineScope = scope

    val inbox: RequestsInbox = RequestsInbox(session.api) { session.account }

    fun requests(): RequestsPresenter = RequestsPresenter(session.api, { session.account }, inbox, requestsScope)

    fun askReview(askId: Long): AskReviewPresenter = AskReviewPresenter(session.api, { session.account }, askId)

    fun ask(
        kind: String,
        tmdb: String,
        fourK: Boolean,
    ): AskPresenter = AskPresenter(session.api, inbox, kind, tmdb, fourK)

    fun askShowRef(
        ref: String,
        source: String,
    ): AskPresenter = AskPresenter(session.api, inbox, "show", "", false, ref, source)

    fun addShowRef(
        ref: String,
        source: String,
        name: String,
    ): AddTitlePresenter {
        val access = TitleAccess.of(session.account, "show")
        return AddTitlePresenter(
            session.api,
            "show",
            name,
            "",
            null,
            access.manage,
            access.handsOff,
            false,
            emptyList(),
            0,
            null,
            emptyList(),
            ref,
            source,
        ) {
        }
    }

    fun askMusic(
        artist: String,
        name: String,
        album: String,
        edition: String,
    ): AskMusicPresenter = AskMusicPresenter(session.api, inbox, artist, name, album, edition)

    fun reports(): ReportsPresenter = ReportsPresenter(session.api, { session.account }, inbox)

    fun reportProblem(
        titleId: Long,
        season: Int,
        itemId: Long,
        albumId: Long,
        versionId: Long,
    ): ReportProblemPresenter = ReportProblemPresenter(session.api, titleId, season, itemId, albumId, versionId)

    fun settingsSources(): SettingsSourcesPresenter = SettingsSourcesPresenter(session.api) { session.account }

    fun settingsBridges(): SettingsBridgePresenter = SettingsBridgePresenter(session.api, { session.account }, reauthGate())

    fun settingsSourceCheck(): SettingsSourceCheckPresenter = SettingsSourceCheckPresenter(session.api)

    fun settingsSourceHealth(id: Long): SettingsSourceHealthPresenter = SettingsSourceHealthPresenter(session.api, { session.account }, id)

    fun requestSettings(): RequestSettingsPresenter = RequestSettingsPresenter(session.api) { session.account }

    fun outsideLists(): OutsideListsPresenter = OutsideListsPresenter(session.api) { session.account }

    fun neverAdd(): NeverAddPresenter = NeverAddPresenter(session.api) { session.account }

    private val discoverWho: () -> String = { session.account?.let { "${it.serverUrl}|${it.userId}" }.orEmpty() }
    private val ownedLibrary = OwnedLibrary(session.api, discoverWho)
    private val discoverPrefs = DiscoverPrefs(store, discoverWho)

    fun home(utcOffsetSeconds: Int): HomePresenter = HomePresenter(session.api, { session.account }, ownedLibrary, utcOffsetSeconds)

    fun explore(
        region: String,
        timeZone: String,
    ): ExplorePresenter = ExplorePresenter(session.api, { session.account }, ownedLibrary, discoverPrefs, region, timeZone)

    fun exploreGenre(
        type: ExploreType,
        genre: Int,
        region: String,
    ): GenrePresenter = GenrePresenter(session.api, { session.account }, ownedLibrary, type, genre, region)

    fun popular(utcOffsetSeconds: Int): PopularPresenter =
        PopularPresenter(session.api, { session.account }, ownedLibrary, discoverPrefs) { localToday(utcOffsetSeconds) }

    fun search(): SearchPresenter = SearchPresenter(session.api, { session.account }, ownedLibrary, discoverPrefs)

    fun browse(): BrowsePresenter = BrowsePresenter(session.api) { session.account }

    fun browseView(link: BrowseLink): BrowseViewPresenter = BrowseViewPresenter(session.api, { session.account }, ownedLibrary, link)

    fun peopleBrowse(): PeopleBrowsePresenter = PeopleBrowsePresenter(session.api)

    fun person(id: String): PersonPresenter = PersonPresenter(session.api, { session.account }, ownedLibrary, discoverPrefs, id)

    fun movieSeries(id: String): SeriesPresenter = SeriesPresenter(session.api, { session.account }, id)

    fun hidden(userId: Long): HiddenPresenter = HiddenPresenter(session.api, userId.takeIf { it >= 0 })

    fun hideTitle(
        kind: CardKind,
        tmdb: String,
        name: String,
        genres: List<String>,
    ): HideSheetPresenter = HideSheetPresenter(session.api, { session.account }, tmdb, kind, name, genres)

    fun exploreStats(): ExploreStatsPresenter = ExploreStatsPresenter(session.api) { session.account }

    val downloadBadges: DownloadBadges by lazy { DownloadBadges(session.api, { session.account }) }

    fun downloads(): DownloadsPresenter = DownloadsPresenter(session.api, session.liveStatus, downloadBadges, { session.account })

    fun downloadDetail(row: DownloadRow): DownloadDetailPresenter =
        DownloadDetailPresenter(
            session.api,
            row,
            session.account?.can(Need.MANAGE_LIBRARY) == true,
            session.account?.can(Need.SETTINGS) == true,
        )

    fun history(
        titleId: Long,
        episodeId: Long,
    ): HistoryPresenter = HistoryPresenter(session.api, { session.account }, titleId, episodeId)

    fun settingsPickRules(): SettingsPickRulesPresenter = SettingsPickRulesPresenter(session.api) { session.account }

    fun settingsPickRuleEdit(
        id: Long,
        from: Long,
    ): SettingsPickRuleEditPresenter = SettingsPickRuleEditPresenter(session.api, { session.account }, id, from)

    fun calendar(): CalendarPresenter = CalendarPresenter(session.api, { session.account })

    fun settingsHome(): SettingsHomePresenter = SettingsHomePresenter(session.api, { session.account }, downloadBadges, inbox)

    fun settingsLookAppearance(): SettingsLookAppearancePresenter = SettingsLookAppearancePresenter(session.api) { session.account }

    fun settingsLookDefaults(): SettingsLookDefaultsPresenter = SettingsLookDefaultsPresenter(session.api) { session.account }

    fun settingsLookMetadata(): SettingsLookMetadataPresenter = SettingsLookMetadataPresenter(session.api) { session.account }

    fun settingsMediaServers(): SettingsMediaServersPresenter =
        SettingsMediaServersPresenter(session.api, { session.account }, reauthGate())

    fun settingsApi(): SettingsApiPresenter = SettingsApiPresenter(session.api, { session.account }, reauthGate())

    fun settingsAi(): SettingsAiPresenter = SettingsAiPresenter(session.api, { session.account }, reauthGate())

    fun settingsRemoteAccessUrl(): String = session.account?.let { SettingsKeysAddresses.remoteAccess(it.serverUrl) }.orEmpty()

    fun settingsHealthChecks(): SettingsHealthChecksPresenter = SettingsHealthChecksPresenter(session.api) { session.account }

    fun settingsControlsParts(): SettingsControlsPartsPresenter =
        SettingsControlsPartsPresenter(
            session.api,
            { session.account },
            reauthGate(),
            { session.refresh() },
        )

    fun settingsControlsThisApp(): SettingsControlsThisAppPresenter =
        SettingsControlsThisAppPresenter(session.api, { session.account }, reauthGate())

    fun settingsControlsDanger(): SettingsControlsDangerPresenter =
        SettingsControlsDangerPresenter(
            session.api,
            { session.account },
            reauthGate(),
            { session.refresh() },
        )

    fun settingsControlsSchedules(): SettingsControlsSchedulesPresenter =
        SettingsControlsSchedulesPresenter(session.api, { session.account })

    fun settingsAlerts(): SettingsServerAlertsPresenter = SettingsServerAlertsPresenter(session.api) { session.account }

    fun settingsBackups(): SettingsServerBackupsPresenter = SettingsServerBackupsPresenter(session.api, { session.account }, reauthGate())

    fun settingsLogs(): SettingsServerLogsPresenter = SettingsServerLogsPresenter(session.api, { session.account }, reauthGate())

    fun settingsSignIn(): SettingsSignInPresenter = SettingsSignInPresenter(session.api, { session.account }, reauthGate())

    fun settingsSubtitles(): SettingsSubtitlePresenter = SettingsSubtitlePresenter(session.api) { session.account }

    fun settingsNaming(): SettingsNamingPresenter = SettingsNamingPresenter(session.api) { session.account }

    fun settingsSearch(): SettingsSearchPresenter = SettingsSearchPresenter(session.api) { session.account }

    fun settingsDownloaders(): SettingsDownloadersPresenter = SettingsDownloadersPresenter(session.api) { session.account }

    fun settingsDownloaderRules(): SettingsDownloaderRulesPresenter = SettingsDownloaderRulesPresenter(session.api) { session.account }

    fun settingsStorage(): SettingsStoragePresenter = SettingsStoragePresenter(session.api) { session.account }

    fun settingsStorageGroups(): SettingsStorageGroupsPresenter = SettingsStorageGroupsPresenter(session.api) { session.account }

    fun reauthGate(): ReauthGate = ReauthGate({ password, code -> session.reauth(password, code) }, { session.account })

    fun invite(target: InviteTarget): InviteFlow = InviteFlow(session, target)

    fun accountProfile(): AccountProfilePresenter = AccountProfilePresenter(session.api, { session.account }) { session.refresh() }

    fun accountSecurity(): AccountSecurityPresenter =
        AccountSecurityPresenter(session.api, { session.account }, reauthGate()) { session.refresh() }

    fun accountDevices(userId: Long?): AccountDevicesPresenter = AccountDevicesPresenter(session.api, userId)

    fun accountWizard(): AccountWizardPresenter =
        AccountWizardPresenter(session.api, { session.account }, reauthGate()) { session.refresh() }

    fun people(): PeoplePresenter = PeoplePresenter(session.api, { session.account }, reauthGate())

    fun aiConnect(link: String): AiConnectPresenter = AiConnectPresenter(session.api, { session.account }, reauthGate(), link)

    fun aiApprovals(): AiApprovalsPresenter = AiApprovalsPresenter(session.api)

    fun apiKeys(): AccountKeysPresenter = AccountKeysPresenter(session.api, reauthGate(), false)

    fun aiKeys(): AccountKeysPresenter = AccountKeysPresenter(session.api, reauthGate(), true)

    fun importPeople(kind: String): AccountImportPresenter = AccountImportPresenter(session.api, reauthGate(), kind)

    fun musicAccess(): MusicAccess = MusicAccess.of(session.account)

    fun musicArtist(
        mbid: String,
        utcOffsetSeconds: Int,
    ): MusicArtistPresenter = MusicArtistPresenter(session.api, { session.account }, mbid) { localToday(utcOffsetSeconds) }

    fun musicAlbum(
        mbid: String,
        artist: String,
    ): MusicAlbumPresenter = MusicAlbumPresenter(session.api, { session.account }, mbid, artist)

    fun musicRows(
        kind: String,
        slug: String,
        region: String,
        utcOffsetSeconds: Int,
    ): MusicRowsPresenter = MusicRowsPresenter(session.api, { session.account }, kind, slug, region) { localToday(utcOffsetSeconds) }

    fun musicNew(
        region: String,
        utcOffsetSeconds: Int,
    ): MusicNewPresenter = MusicNewPresenter(session.api, { session.account }, region) { localToday(utcOffsetSeconds) }

    fun musicBrowse(region: String): MusicBrowsePresenter = MusicBrowsePresenter(session.api, region)

    fun musicSearch(): MusicSearchPresenter = MusicSearchPresenter(session.api) { session.account }

    fun musicAdd(
        mbid: String,
        name: String,
    ): MusicAddPresenter = MusicAddPresenter(session.api, { session.account }, mbid, name)

    fun musicSettings(): MusicSettingsPresenter = MusicSettingsPresenter(session.api) { session.account }

    fun musicUnmatched(): MusicUnmatchedPresenter = MusicUnmatchedPresenter(session.api) { session.account }

    fun musicLibraryArtist(
        titleId: Long,
        utcOffsetSeconds: Int,
    ): MusicLibraryArtistPresenter = MusicLibraryArtistPresenter(session.api, { session.account }, titleId) { localToday(utcOffsetSeconds) }

    fun musicLibraryAlbum(
        titleId: Long,
        albumId: Long,
        utcOffsetSeconds: Int,
    ): MusicLibraryAlbumPresenter =
        MusicLibraryAlbumPresenter(session.api, {
            session.account
        }, titleId, albumId) { localToday(utcOffsetSeconds) }

    fun musicLeftovers(titleId: Long): MusicLeftoversPresenter = MusicLeftoversPresenter(session.api, titleId) {}

    fun musicRename(titleId: Long): RenamePresenter = RenamePresenter(session.api, titleId, -1) {}

    fun musicRemove(
        titleId: Long,
        name: String,
        albumId: Long,
    ): RemovePresenter =
        RemovePresenter(
            session.api,
            titleId,
            name,
            false,
            -1,
            emptyList(),
            session.account?.handsOff == true,
            albumId,
            emptyList(),
            true,
        ) {}
}
