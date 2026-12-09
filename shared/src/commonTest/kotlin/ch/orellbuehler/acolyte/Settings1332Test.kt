package ch.orellbuehler.acolyte

import ch.orellbuehler.acolyte.api.ApiJson
import ch.orellbuehler.acolyte.api.model.DownloaderInfo
import ch.orellbuehler.acolyte.api.model.HealthCheck
import ch.orellbuehler.acolyte.api.model.SettingsServerAlert
import ch.orellbuehler.acolyte.api.model.SettingsSourceSeedGoal
import ch.orellbuehler.acolyte.api.model.SettingsStatusAnswer
import ch.orellbuehler.acolyte.api.model.SettingsStatusItem
import ch.orellbuehler.acolyte.feature.Phase
import ch.orellbuehler.acolyte.feature.Tone
import ch.orellbuehler.acolyte.feature.acquisition.SettingsNamingWordSet
import ch.orellbuehler.acolyte.feature.acquisition.downloaders.FAILED_NOTHING_WAIT
import ch.orellbuehler.acolyte.feature.acquisition.downloaders.SettingsDownloaderForm
import ch.orellbuehler.acolyte.feature.acquisition.downloaders.SettingsDownloaderIssue
import ch.orellbuehler.acolyte.feature.acquisition.downloaders.SettingsDownloaderKind
import ch.orellbuehler.acolyte.feature.acquisition.downloaders.SettingsDownloaderRulesPresenter
import ch.orellbuehler.acolyte.feature.acquisition.downloaders.SettingsDownloaderSwitch
import ch.orellbuehler.acolyte.feature.acquisition.settingsNamingWords
import ch.orellbuehler.acolyte.feature.downloads.DownloadBadges
import ch.orellbuehler.acolyte.feature.health.HealthPresenter
import ch.orellbuehler.acolyte.feature.music.MusicSettingsPresenter
import ch.orellbuehler.acolyte.feature.quality.PickBody
import ch.orellbuehler.acolyte.feature.quality.SettingsPickRuleChoices
import ch.orellbuehler.acolyte.feature.quality.checkPickRuleBody
import ch.orellbuehler.acolyte.feature.quality.moveTrait
import ch.orellbuehler.acolyte.feature.quality.toBody
import ch.orellbuehler.acolyte.feature.quality.toForm
import ch.orellbuehler.acolyte.feature.requests.RequestsInbox
import ch.orellbuehler.acolyte.feature.settings.SettingsCatalog
import ch.orellbuehler.acolyte.feature.settings.SettingsHomeLogic
import ch.orellbuehler.acolyte.feature.settings.SettingsHomePresenter
import ch.orellbuehler.acolyte.feature.settings.SettingsHomeStanding
import ch.orellbuehler.acolyte.feature.settings.SettingsPage
import ch.orellbuehler.acolyte.feature.settings.look.SettingsLookAppearancePresenter
import ch.orellbuehler.acolyte.feature.settings.look.SettingsLookAppearanceSaved
import ch.orellbuehler.acolyte.feature.settings.server.SETTINGS_SERVER_THREAD_MAX
import ch.orellbuehler.acolyte.feature.settings.server.SettingsServerAlertField
import ch.orellbuehler.acolyte.feature.settings.server.SettingsServerAlertForm
import ch.orellbuehler.acolyte.feature.settings.server.SettingsServerAlertKind
import ch.orellbuehler.acolyte.feature.settings.server.SettingsServerLogsPresenter
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusGroup
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusInput
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusNoticeKind
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusReason
import ch.orellbuehler.acolyte.feature.settings.status.SettingsStatusRules
import ch.orellbuehler.acolyte.feature.sources.SettingsSourceForm
import ch.orellbuehler.acolyte.feature.sources.SettingsSourceProblem
import ch.orellbuehler.acolyte.feature.sources.SettingsSourceSites
import ch.orellbuehler.acolyte.session.Role
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Settings1332Test {
    private fun owner() = testAccount(Role.OWNER, emptyList())

    @Test
    fun theDiscreetSwitchTurnsTheSignInArtOff() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/my/profile", """{"display_name":"Ana","username":"ana","language":"en"}""")
            server.json("GET", "/api/v1/settings/ui", """{"autoplay_trailers":true,"signin_library_art":true,"discreet_signin":false}""")
            server.json("PUT", "/api/v1/settings/ui", """{"autoplay_trailers":true,"signin_library_art":true,"discreet_signin":true}""")
            val presenter = SettingsLookAppearancePresenter(server.api()) { owner() }
            presenter.load()
            assertFalse(presenter.state.value.discreetSignin)
            assertTrue(presenter.state.value.signInArtEnabled)
            presenter.setDiscreetSignin(true)
            val s = presenter.state.value
            assertTrue(s.discreetSignin)
            assertFalse(s.signInArtEnabled)
            assertEquals(SettingsLookAppearanceSaved.DISCREET_ON, s.saved)
            assertEquals("""{"discreet_signin":true}""", server.request("PUT", "/api/v1/settings/ui").body)
        }

    @Test
    fun aServerWithoutTheDiscreetFieldKeepsItOff() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/my/profile", """{"display_name":"Ana","username":"ana","language":"en"}""")
            server.json("GET", "/api/v1/settings/ui", """{"autoplay_trailers":true,"signin_library_art":false}""")
            val presenter = SettingsLookAppearancePresenter(server.api()) { owner() }
            presenter.load()
            assertFalse(presenter.state.value.discreetSignin)
            assertTrue(presenter.state.value.showEveryone)
        }

    private fun logs(
        server: FakeServer,
        role: Role,
    ) = SettingsServerLogsPresenter(server.api(), { testAccount(role, emptyList()) }, testGate(testAccount(role, emptyList())))

    @Test
    fun theOwnerChangesTheLogLevel() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/logs", """{"lines":[],"total":0,"offset":0,"limit":100}""")
            server.json("GET", "/api/v1/settings/ui", """{"log_level":"info"}""")
            server.json("PUT", "/api/v1/settings/ui", """{"log_level":"verbose"}""")
            val presenter = logs(server, Role.OWNER)
            presenter.load()
            var s = presenter.state.value
            assertTrue(s.showLevel && s.canSetLevel && s.isOwner)
            assertEquals("info", s.writeLevel)
            presenter.setLevel("loud")
            assertEquals(0, server.requests.count { it.method == "PUT" })
            presenter.setLevel("verbose")
            s = presenter.state.value
            assertEquals("verbose", s.writeLevel)
            assertEquals("""{"log_level":"verbose"}""", server.request("PUT", "/api/v1/settings/ui").body)
        }

    @Test
    fun anAdminSeesTheLogLevelButCannotChangeIt() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/logs", """{"lines":[],"total":0,"offset":0,"limit":100}""")
            server.json("GET", "/api/v1/settings/ui", """{"log_level":"warn"}""")
            val presenter = logs(server, Role.ADMIN)
            presenter.load()
            val s = presenter.state.value
            assertTrue(s.showLevel)
            assertFalse(s.canSetLevel)
            presenter.setLevel("error")
            assertEquals(0, server.requests.count { it.method == "PUT" })
        }

    @Test
    fun aServerWithoutTheLevelHidesTheControl() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/logs", """{"lines":[],"total":0,"offset":0,"limit":100}""")
            server.json("GET", "/api/v1/settings/ui", """{"autoplay_trailers":true}""")
            val presenter = logs(server, Role.OWNER)
            presenter.load()
            assertFalse(presenter.state.value.showLevel)
        }

    private val musicSettings =
        """{"album_choice":"all","new_albums":"all","album_types":["album"],"secondary_types":["studio"],"release_statuses":["official"],
            "pressing_rule":"common","musicbrainz_url":"","musicbrainz_allow_local_network":false,"cache_hours":24}"""

    @Test
    fun theSavedMusicDefaultsCanGoToArtistsAlreadyInTheLibrary() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/settings/music", musicSettings)
            server.json("POST", "/api/v1/settings/music/apply", """{"artists":3}""")
            val presenter = MusicSettingsPresenter(server.api()) { owner() }
            presenter.load()
            assertTrue(presenter.state.value.canApply)
            presenter.setHours("48")
            assertFalse(presenter.state.value.canApply)
            presenter.discard()
            presenter.setMonitorNew(true)
            presenter.apply()
            val s = presenter.state.value
            assertEquals(3, s.applied)
            assertFalse(s.applying)
            assertEquals("""{"monitor":true}""", server.request("POST", "/api/v1/settings/music/apply").body)
            presenter.setMonitorNew(false)
            assertNull(presenter.state.value.applied)
            presenter.apply()
            assertEquals("""{"monitor":false}""", server.request("POST", "/api/v1/settings/music/apply").body)
        }

    @Test
    fun applyingNeedsTheLibraryRightAndAFailureShowsInTheState() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/settings/music", musicSettings)
            val member = MusicSettingsPresenter(server.api()) { testAccount(Role.MEMBER, listOf("settings")) }
            member.load()
            assertFalse(member.state.value.canApply)
            member.apply()
            assertEquals(0, server.requests.count { it.method == "POST" })
            val presenter = MusicSettingsPresenter(server.api()) { owner() }
            presenter.load()
            presenter.apply()
            assertNull(presenter.state.value.applied)
            assertTrue(presenter.state.value.applyError != null)
            presenter.dismissApply()
            assertNull(presenter.state.value.applyError)
        }

    @Test
    fun aTelegramTopicIsDigitsOnlyAndSentOnlyForTelegram() {
        val form =
            SettingsServerAlertForm
                .blank()
                .withKind(SettingsServerAlertKind.TELEGRAM)
                .withText(SettingsServerAlertField.ALERT_NAME, "Phone")
                .withText(SettingsServerAlertField.BOT_TOKEN, "123:AAH")
                .withText(SettingsServerAlertField.CHAT_ID, "-100123")
                .withText(SettingsServerAlertField.THREAD_ID, "12x34 ")
        assertEquals("1234", form.threadId)
        assertTrue(form.canSave)
        assertEquals("1234", form.toInput().threadId)
        val long = form.withText(SettingsServerAlertField.THREAD_ID, "9".repeat(40))
        assertEquals(SETTINGS_SERVER_THREAD_MAX, long.threadId.length)
        val saved = SettingsServerAlertForm.from(SettingsServerAlert(id = 1, name = "Phone", kind = "telegram", threadId = "77"))
        assertEquals("77", saved.threadId)
        assertEquals("", saved.copy(threadId = "").toInput().threadId)
        val ntfy = SettingsServerAlertForm.blank().withKind(SettingsServerAlertKind.NTFY).withText(SettingsServerAlertField.THREAD_ID, "5")
        assertNull(ntfy.toInput().threadId)
    }

    private val qbit =
        """{"id":1,"name":"qBit","kind":"qbittorrent","protocol":"torrent","url":"http://nas:8090","username":"ana","secret":"••••••••",
            "category":"holyarrs","priority":1,"writable":true,"category_after_import":"done","category_after_replace":"replaced"}"""

    private fun info(json: String): DownloaderInfo = Json { ignoreUnknownKeys = true }.decodeFromString(DownloaderInfo.serializer(), json)

    @Test
    fun qbittorrentCanBeAddedWithoutASignIn() {
        val form = SettingsDownloaderForm.starting(SettingsDownloaderKind.QBITTORRENT).copy(name = "qBit", url = "http://nas:8090")
        assertTrue(form.noSignIn)
        assertTrue(form.issues.isEmpty())
        assertTrue(form.canSave)
        assertNull(form.body().clearSecret)
        assertTrue(form.copy(login = true, username = "ana").issues.contains(SettingsDownloaderIssue.SECRET))
        assertFalse(form.copy(login = true, username = "ana", secret = "pw").issues.contains(SettingsDownloaderIssue.SECRET))
    }

    @Test
    fun droppingTheSignInOfASavedDownloaderClearsItsKey() {
        val saved = SettingsDownloaderForm.fromInfo(info(qbit))
        assertTrue(saved.login)
        val dropped = saved.copy(login = false, username = "", secret = "")
        assertTrue(dropped.issues.isEmpty())
        assertEquals(true, dropped.body().clearSecret)
        val keyed = saved.copy(login = false, username = "", secret = "abc")
        assertNull(keyed.body().clearSecret)
        assertNull(saved.body().clearSecret)
    }

    @Test
    fun theCategoryForReplacedTorrentsFollowsTheImportRules() {
        val saved = SettingsDownloaderForm.fromInfo(info(qbit))
        assertEquals("replaced", saved.categoryAfterReplace)
        assertEquals("replaced", saved.body().categoryAfterReplace)
        assertTrue(saved.issues.isEmpty())
        assertTrue(saved.copy(categoryAfterReplace = "holyarrs").issues.contains(SettingsDownloaderIssue.AFTER_REPLACE_SAME))
        assertTrue(saved.copy(categoryAfterReplace = "a\\b").issues.contains(SettingsDownloaderIssue.AFTER_REPLACE))
        assertEquals("", saved.copy(categoryAfterReplace = "").body().categoryAfterReplace)
        val sab = SettingsDownloaderForm.starting(SettingsDownloaderKind.SABNZBD).copy(name = "Sab", url = "http://nas:8080", secret = "k")
        assertNull(sab.body().categoryAfterReplace)
    }

    @Test
    fun whenNothingElsePassesIsAskOrWait() =
        runTest {
            val server = FakeServer()
            server.json(
                "GET",
                "/api/v1/settings/downloaders",
                """{"stalled_after_hours":6,"stalled_act_hours":24,"remove_failed":true,"grab_spacing_seconds":2,""" +
                    """"failed_nothing_passes":"ask"}""",
            )
            server.on("PUT", "/api/v1/settings/downloaders") { respondJson((it.body as TextContent).text) }
            val presenter = SettingsDownloaderRulesPresenter(server.api()) { owner() }
            presenter.load()
            assertTrue(presenter.state.value.showFailedNothing)
            assertFalse(presenter.state.value.failedNothingWaits)
            presenter.setFailedNothing(true)
            assertTrue(presenter.state.value.dirty)
            presenter.save()
            val sent = server.request("PUT", "/api/v1/settings/downloaders").body.orEmpty()
            assertTrue(sent.contains("\"failed_nothing_passes\":\"$FAILED_NOTHING_WAIT\""))
            assertTrue(presenter.state.value.failedNothingWaits)
        }

    @Test
    fun anOlderServerHasNoFailedNothingChoice() =
        runTest {
            val server = FakeServer()
            server.json("GET", "/api/v1/settings/downloaders", """{"stalled_after_hours":6,"stalled_act_hours":24}""")
            server.on("PUT", "/api/v1/settings/downloaders") { respondJson((it.body as TextContent).text) }
            val presenter = SettingsDownloaderRulesPresenter(server.api()) { owner() }
            presenter.load()
            assertFalse(presenter.state.value.showFailedNothing)
            presenter.setSwitch(SettingsDownloaderSwitch.TURN_DOWN, true)
            presenter.save()
            assertFalse(
                server
                    .request("PUT", "/api/v1/settings/downloaders")
                    .body
                    .orEmpty()
                    .contains("failed_nothing_passes"),
            )
        }

    private val torrentSource =
        SettingsSourceForm.blank().copy(name = "Jackett", url = "https://jackett.example/api", apiKey = "abc")

    @Test
    fun aSourceSeedGoalIsSentInMinutes() {
        val goal =
            torrentSource
                .copy(seedRatio = "1,5", seedHours = "48", packHours = "72.5")
                .body()
                .limits.seedGoal
        assertEquals(SettingsSourceSeedGoal(ratio = 1.5, minutes = 2880, packMinutes = 4350), goal)
        assertNull(torrentSource.body().limits.seedGoal)
        assertEquals(
            SettingsSourceSeedGoal(ratio = 2.0),
            torrentSource
                .copy(seedRatio = "2")
                .body()
                .limits.seedGoal,
        )
    }

    @Test
    fun emptyingTheGoalOfASourceThatHadOneClearsIt() {
        val had = torrentSource.copy(hadSeedGoal = true)
        assertEquals(SettingsSourceSeedGoal(), had.body().limits.seedGoal)
        val usenet = had.copy(format = "newznab", protocolName = "usenet", seedRatio = "3")
        assertFalse(usenet.showSeedGoal)
        assertEquals(SettingsSourceSeedGoal(), usenet.body().limits.seedGoal)
        assertNull(
            usenet
                .copy(hadSeedGoal = false)
                .body()
                .limits.seedGoal,
        )
    }

    @Test
    fun seedGoalFieldsAreChecked() {
        assertTrue(torrentSource.copy(seedRatio = "abc").problems().contains(SettingsSourceProblem.SEED_RATIO))
        assertTrue(torrentSource.copy(seedRatio = "100000").problems().contains(SettingsSourceProblem.SEED_RATIO))
        assertTrue(torrentSource.copy(seedHours = "x").problems().contains(SettingsSourceProblem.SEED_HOURS))
        assertTrue(torrentSource.copy(seedHours = "99999999").problems().contains(SettingsSourceProblem.SEED_HOURS))
        assertTrue(torrentSource.copy(packHours = "-1").problems().contains(SettingsSourceProblem.PACK_HOURS))
        assertTrue(torrentSource.copy(seedRatio = "1.5", seedHours = "24", packHours = "").problems().isEmpty())
    }

    @Test
    fun nyaaIsABuiltInSite() {
        val nyaa = SettingsSourceSites.byId("nyaa")
        assertEquals("Nyaa", nyaa?.name)
        assertEquals("https://nyaa.si", nyaa?.url)
        assertEquals(listOf("movie", "tv"), nyaa?.kinds)
        assertFalse(nyaa?.needsUser ?: true)
        assertTrue(
            SettingsSourceSites.all
                .map { it.id }
                .toSet()
                .size == SettingsSourceSites.all.size,
        )
    }

    private val ruleJson =
        SERVER_BODY
            .replace("\"never\":[\"sample\"]", "\"never\":[\"sample\",\"packed\"],\"keep\":[\"hevc\"]")
            .replace("\"prefer\":\"either\"", "\"prefer\":\"usenet\",\"first\":true")

    private fun ruleOf(text: String = ruleJson) =
        ApiJson.lenient
            .parseToJsonElement(text)
            .jsonObject
            .let { PickBody.from(it).toForm("Mine", listOf("movie"), it) }

    @Test
    fun pickRulesCarryKeepPackedAndPreferredProtocolFirst() {
        val form = ruleOf()
        assertEquals(listOf("hevc"), form.keep)
        assertEquals(listOf("sample", "packed"), form.never)
        assertTrue(form.protocolFirst && form.showProtocolFirst)
        assertEquals(ApiJson.lenient.parseToJsonElement(ruleJson), form.toBody().toJson())
        assertTrue(checkPickRuleBody("Mine", listOf("movie"), form.toBody(), setOf("own:3")).isEmpty())
        assertFalse(ruleOf(SERVER_BODY).protocolFirst)
        val plain = ruleOf(SERVER_BODY).toBody().toJson().jsonObject
        assertFalse(plain.containsKey("keep"))
        assertFalse(plain.getValue("protocol").jsonObject.containsKey("first"))
        assertFalse(ruleOf(SERVER_BODY).showProtocolFirst)
    }

    @Test
    fun aTraitIsInOneOfMustHaveNeverAndKeepAsTheWebDoes() {
        val form = ruleOf(SERVER_BODY)
        val kept = moveTrait(form, "keep", "hevc")
        assertEquals(listOf("hevc"), kept.keep)
        assertEquals(kept, moveTrait(kept, "keep", "hevc"))
        val never = moveTrait(kept, "never", "hevc")
        assertEquals(emptyList(), never.keep)
        assertTrue("hevc" in never.never)
        val must = moveTrait(never, "must_have", "hevc")
        assertFalse("hevc" in must.never)
        assertEquals(listOf("hevc"), must.mustHave)
        val back = moveTrait(must, "keep", "hevc")
        assertEquals(listOf("hevc"), back.keep)
        assertTrue("packed" in moveTrait(form, "never", "packed").never)
    }

    @Test
    fun pickRuleChecksKnowKeepAndPacked() {
        val body = ruleOf(SERVER_BODY).toBody()
        val own = setOf("own:3")

        fun verdict(b: PickBody) = checkPickRuleBody("a", listOf("movie"), b, own)
        assertTrue(verdict(body.copy(never = listOf("packed"))).isEmpty())
        assertEquals("cannot_be_must", verdict(body.copy(mustHave = listOf("packed")))["must_have"]?.code)
        assertEquals("cannot_be_keep", verdict(body.copy(keep = listOf("sample")))["keep"]?.code)
        assertEquals("cannot_be_keep", verdict(body.copy(keep = listOf("packed")))["keep"]?.code)
        assertEquals("keep_never", verdict(body.copy(keep = listOf("hevc"), never = listOf("hevc")))["keep"]?.code)
        assertEquals("trait_once", verdict(body.copy(keep = listOf("hevc", "hevc")))["keep"]?.code)
        assertEquals("not_trait", verdict(body.copy(keep = listOf("flac")))["keep"]?.code)
        assertEquals(57, SettingsPickRuleChoices.languages.size)
        assertEquals(SettingsPickRuleChoices.languages.size, SettingsPickRuleChoices.languages.toSet().size)
        assertTrue(SettingsPickRuleChoices.languages.containsAll(listOf("mn", "rm", "af", "bs", "sl")))
        assertTrue(verdict(body.copy(languages = listOf("mn", "is", "fa"))).isEmpty())
    }

    @Test
    fun theMetadataRowSaysOwnKeysAreCoveringForTheShippedKeyWhenItIsDown() {
        val own = SettingsStatusRules.build(SettingsStatusInput(metadataUp = false, metadataOwnKey = true)).single()
        assertEquals(Tone.WAIT, own.tone)
        assertEquals(SettingsStatusReason.METADATA_OWN_KEY, own.reasonKind)
        val down = SettingsStatusRules.build(SettingsStatusInput(metadataUp = false)).single()
        assertEquals(Tone.FAIL, down.tone)
        assertEquals(SettingsStatusReason.METADATA_DOWN, down.reasonKind)
        val owned = SettingsStatusInput(metadataUp = true, metadataOwnKey = true, metadataAt = "2026-11-24T11:00:00Z")
        val up = SettingsStatusRules.build(owned).single()
        assertEquals(Tone.OK, up.tone)
    }

    private fun check(
        key: String,
        kind: String,
        state: String,
    ) = HealthCheck(
        id = 1,
        key = key,
        kind = kind,
        subject = "/media/movies",
        state = state,
        message = "m",
        checkedAt = "2026-11-24T11:00:00Z",
    )

    @Test
    fun aNoHardlinkWarningNamesItsFolder() {
        val rows =
            SettingsStatusRules
                .build(
                    SettingsStatusInput(
                        checks =
                            listOf(
                                check("library_folder:7", "library_folder", "warning"),
                                check("library_folder:8", "library_folder", "error"),
                            ),
                    ),
                )
        assertEquals(7, rows[0].copies)
        assertEquals(SettingsStatusGroup.LIBRARY, rows[0].group)
        assertEquals(0, rows[1].copies)
    }

    @Test
    fun theStatusPageMarksCopyingAsExpectedAndCanUndoIt() =
        runTest {
            val server = FakeServer()
            server.statusRoutes()
            server.json(
                "GET",
                "/api/v1/health/checks",
                """{"checks":[{"id":1,"key":"library_folder:7","kind":"library_folder","subject":"/media/movies","state":"warning",
                    "message":"Copies, not links","checked_at":"2026-11-24T10:00:00Z"}],"worst":"warning","sync":null}""",
            )
            server.json("PUT", "/api/v1/library-folders/7", """{"id":7,"copies_expected":true}""")
            val api = server.api(server.client(listOf(FakeServer.SESSION), csrf = "token"))
            val presenter = HealthPresenter(api, { downloadsAccount() }, { 0L })
            presenter.load()
            assertEquals(Phase.READY, presenter.state.value.status.phase)
            presenter.markCopiesExpected("library_folder:7")
            assertEquals("""{"copies_expected":true}""", server.request("PUT", "/api/v1/library-folders/7").body)
            assertEquals(
                SettingsStatusNoticeKind.COPIES_SET,
                presenter.state.value.notice
                    ?.kind,
            )
            assertEquals(
                7,
                presenter.state.value.notice
                    ?.row
                    ?.copies,
            )
            presenter.undoCopiesExpected(7)
            assertEquals("""{"copies_expected":false}""", server.request("PUT", "/api/v1/library-folders/7").body)
            assertEquals(
                SettingsStatusNoticeKind.COPIES_UNDONE,
                presenter.state.value.notice
                    ?.kind,
            )
            assertEquals(
                "library_folder:7",
                presenter.state.value.notice
                    ?.row
                    ?.key,
            )
        }

    @Test
    fun aFailedSaveOfCopyingIsExpectedShowsAnError() =
        runTest {
            val server = FakeServer()
            server.statusRoutes()
            server.json(
                "GET",
                "/api/v1/health/checks",
                """{"checks":[{"id":1,"key":"library_folder:7","kind":"library_folder","subject":"/m","state":"warning",""" +
                    """"message":"x"}],"worst":"warning"}""",
            )
            val api = server.api(server.client(listOf(FakeServer.SESSION), csrf = "token"))
            val presenter = HealthPresenter(api, { downloadsAccount() }, { 0L })
            presenter.load()
            presenter.markCopiesExpected("library_folder:7")
            assertEquals(
                SettingsStatusNoticeKind.COPIES_FAILED,
                presenter.state.value.notice
                    ?.kind,
            )
            assertTrue(
                presenter.state.value.notice
                    ?.error != null,
            )
        }

    private val noteText = "Library folders: /media/movies: files are copied, not linked"

    private fun statusServer(severity: String = "warning"): FakeServer {
        val server = FakeServer()
        server.json(
            "GET",
            "/api/v1/settings/status",
            """{"items":[{"group":"library","page":"/settings/library-folders","text":"$noteText","severity":"$severity"}],"unset":{},
                "known":["/settings/library-folders"],"metadata_up":true,"no_hardlink":{"$noteText":7}}""",
        )
        server.json("PUT", "/api/v1/library-folders/7", """{"id":7,"copies_expected":true}""")
        server.json("POST", "/api/v1/health/checks/run", """{"checks":[],"worst":"ok"}""")
        return server
    }

    private fun home(server: FakeServer): SettingsHomePresenter {
        val owner = downloadsAccount()
        val api = server.api()
        return SettingsHomePresenter(api, { owner }, DownloadBadges(api, { owner }), RequestsInbox(api) { owner })
    }

    @Test
    fun theSettingsAttentionCardOffersCopyingIsExpected() =
        runTest {
            val server = statusServer()
            val presenter = home(server)
            presenter.load()
            assertEquals(
                7,
                presenter.state.value.reasons
                    .single()
                    .copiesFolder,
            )
            presenter.markCopiesExpected(7)
            assertEquals(7, presenter.state.value.copiesUndo)
            assertEquals("""{"copies_expected":true}""", server.request("PUT", "/api/v1/library-folders/7").body)
            assertEquals(1, server.requests.count { it.path == "/api/v1/health/checks/run" })
            presenter.undoCopiesExpected()
            assertEquals(0, presenter.state.value.copiesUndo)
            assertEquals("""{"copies_expected":false}""", server.request("PUT", "/api/v1/library-folders/7").body)
        }

    @Test
    fun anInfoNoteNeverCountsAsNeedingAttention() =
        runTest {
            val presenter = home(statusServer("info"))
            presenter.load()
            assertFalse(presenter.state.value.needsAttention)
            val answer =
                SettingsStatusAnswer(
                    items = listOf(SettingsStatusItem("connections", "/settings/metadata", "Metadata: your own keys", "info")),
                    known = listOf("/settings/metadata"),
                )
            assertEquals(SettingsHomeStanding.OK to 0, SettingsHomeLogic.standing(answer, listOf("/settings/metadata")))
        }

    @Test
    fun storageIsAnOwnerPageInTheSystemGroup() {
        val owner = discoverAccount(role = "owner", perms = listOf("settings"))
        val admin = discoverAccount(role = "admin", perms = listOf("settings", "manage_library"))
        assertTrue(SettingsPage.STORAGE in SettingsCatalog.pages(owner))
        assertFalse(SettingsPage.STORAGE in SettingsCatalog.pages(admin))
        assertEquals("/settings/storage", SettingsPage.STORAGE.href)
        assertEquals(SettingsPage.STORAGE, SettingsPage.entries.first { it.href == "/settings/storage" })
    }

    @Test
    fun fileWordsAndTheDownloadNameAreOfferedForFolderPatterns() {
        val words =
            mapOf(
                "title" to "t",
                "quality" to "q",
                "release_torrent" to "the name of the download",
                "season" to "s",
                "artist" to "a",
            )
        val movie = settingsNamingWords(words, SettingsNamingWordSet.MOVIE, "").map { it.key }
        assertEquals(listOf("quality", "release_torrent", "title"), movie)
        assertTrue("release_torrent" in settingsNamingWords(words, SettingsNamingWordSet.EPISODE, "").map { it.key })
        assertFalse("release_torrent" in settingsNamingWords(words, SettingsNamingWordSet.MUSIC, "").map { it.key })
        assertEquals(listOf("release_torrent"), settingsNamingWords(words, SettingsNamingWordSet.MOVIE, "torrent").map { it.key })
    }
}
