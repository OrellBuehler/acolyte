package ch.orellbuehler.acolyte.feature.sources

import ch.orellbuehler.acolyte.api.model.SettingsSourceInput
import ch.orellbuehler.acolyte.api.model.SettingsSourceLimits
import ch.orellbuehler.acolyte.api.model.SettingsSourceSeedGoal
import ch.orellbuehler.acolyte.api.model.SettingsSourceSites
import ch.orellbuehler.acolyte.api.model.SettingsSourceUse
import ch.orellbuehler.acolyte.api.model.SourceRef
import ch.orellbuehler.acolyte.feature.library.LibraryLogic
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class SettingsSourceSignIn {
    NONE,
    KEY,
    COOKIE,
    PASSWORD,
}

data class SettingsSourceBuiltIn(
    val id: String,
    val name: String,
    val url: String = "",
    val signIn: SettingsSourceSignIn = SettingsSourceSignIn.NONE,
    val userName: String = "",
    val uses: String = "",
    val keyName: String = "",
    val keyWhere: String = "",
    val secondName: String = "",
    val kinds: List<String> = emptyList(),
    val gapMs: Int = 0,
    val perHour: Int = 0,
    val timeoutMs: Int = 0,
    val experimental: Boolean = false,
    val keyOrCookie: Boolean = false,
) {
    val isTracker: Boolean get() = id == TRACKER

    val protocolName: String
        get() = if (uses == SettingsSourceForm.FORMAT_NEWZNAB) SettingsSourceForm.PROTOCOL_USENET else SettingsSourceForm.PROTOCOL_TORRENT

    val tradesPassword: Boolean get() = uses == AVISTAZ

    val takesToken: Boolean get() = isTracker || uses == TRACKER

    val marksFreeleech: Boolean get() = isTracker || uses in FREELEECH

    companion object {
        const val TRACKER = "unit3d"
        private const val AVISTAZ = "avistaz"
        private const val OLD_IPTORRENTS = "iptorrents"
        private val FREELEECH = setOf(TRACKER, SettingsSourceForm.FORMAT_TORZNAB, AVISTAZ)

        internal fun from(answer: SettingsSourceSites): List<SettingsSourceBuiltIn> =
            answer.sites.map { site ->
                val old = site.signIn.isEmpty() && site.isPrivate
                val keyOrCookie = old && site.id == OLD_IPTORRENTS
                SettingsSourceBuiltIn(
                    id = site.id,
                    name = site.name.ifEmpty { site.id },
                    url = site.url,
                    signIn =
                        when {
                            site.signIn == "key" || keyOrCookie || (old && site.id == TRACKER) -> SettingsSourceSignIn.KEY
                            site.signIn == "cookie" || old -> SettingsSourceSignIn.COOKIE
                            site.signIn == "password" -> SettingsSourceSignIn.PASSWORD
                            else -> SettingsSourceSignIn.NONE
                        },
                    userName = if (keyOrCookie) USER_ID else site.user,
                    uses = site.uses,
                    keyName = site.keyName,
                    keyWhere = site.keyWhere,
                    secondName = site.secondName,
                    kinds = site.kinds,
                    gapMs = site.gapMs,
                    perHour = site.perHour,
                    timeoutMs = site.timeoutMs,
                    experimental = answer.facts[site.id]?.experimental == true,
                    keyOrCookie = keyOrCookie,
                )
            }

        internal const val USER_ID = "user id"
    }
}

enum class SettingsSourceProblem {
    NAME,
    URL,
    URL_QUERY,
    PRIORITY,
    SEEDERS,
    SEARCHES,
    WINDOW,
    GAP,
    TIMEOUT,
    PROXY,
    SITE,
    SITE_USER,
    SITE_NAME,
    SITE_AGENT,
    LANGUAGES,
    SEED_RATIO,
    SEED_HOURS,
    PACK_HOURS,
    PACK_RATIO,
}

enum class SettingsSourceKeyKind {
    NONE,
    API_KEY,
    PASSKEY,
    TOKEN,
    COOKIE,
    PASSWORD,
}

enum class SettingsSourceAddressHint {
    FEED,
    RSS,
    SITE,
    TRACKER,
}

data class SettingsSourceDownloader(
    val id: Long,
    val name: String,
    val protocolName: String,
)

data class SettingsSourceForm(
    val id: Long = 0,
    val isNew: Boolean = true,
    val name: String = "",
    val format: String = FORMAT_TORZNAB,
    val site: String = "",
    val namedSite: String = "",
    val siteUser: String = "",
    val siteLogin: String = LOGIN_PASSKEY,
    val siteAgent: String = "",
    val siteSecret: String = "",
    val protocolName: String = PROTOCOL_TORRENT,
    val url: String = "",
    val apiKey: String = "",
    val feed: Boolean = true,
    val autoSearch: Boolean = true,
    val handSearch: Boolean = true,
    val onlyIfEmpty: Boolean = false,
    val freeleechOnly: Boolean = false,
    val grabsPerWindow: Int = 0,
    val kinds: List<String> = ALL_KINDS,
    val minSeeders: String = "1",
    val priority: String = "25",
    val searchesPerWindow: String = "0",
    val windowHours: String = "1",
    val gapMs: String = "0",
    val timeoutSeconds: String = "30",
    val seedRatio: String = "",
    val seedHours: String = "",
    val packHours: String = "",
    val packRatio: String = "",
    val allowLocalNetwork: Boolean = false,
    val proxy: String = "",
    val proxyPassword: String = "",
    val proxyAllowLocalNetwork: Boolean = false,
    val tags: List<String> = emptyList(),
    val multiLanguages: String = "",
    val noLanguageLanguages: String = "",
    val downloaderId: Long = 0,
    val sendGone: Boolean = false,
    val originalProtocol: String = "",
    val originalDownloaderId: Long = 0,
    val hadSeedGoal: Boolean = false,
    val sites: List<SettingsSourceBuiltIn> = emptyList(),
) {
    val builtIn: SettingsSourceBuiltIn? get() = sites.firstOrNull { it.id == site }

    private val keySite: SettingsSourceBuiltIn?
        get() = if (namedSite.isNotEmpty()) sites.firstOrNull { it.id == namedSite } else builtIn.takeIf { isSite }

    val isSite: Boolean get() = format == FORMAT_SITE

    val isRss: Boolean get() = format == FORMAT_RSS

    private val signIn: SettingsSourceSignIn
        get() = if (isSite) builtIn?.signIn ?: SettingsSourceSignIn.NONE else SettingsSourceSignIn.NONE

    private val passwordSite: Boolean get() = signIn == SettingsSourceSignIn.PASSWORD

    val needsUser: Boolean get() = isSite && !passwordSite && builtIn?.userName?.isNotEmpty() == true

    private val picksLogin: Boolean
        get() = isSite && (builtIn?.keyOrCookie == true || (passwordSite && builtIn?.tradesPassword == false))

    val cookieMode: Boolean
        get() = signIn == SettingsSourceSignIn.COOKIE || (picksLogin && siteLogin == LOGIN_COOKIE)

    val passwordMode: Boolean get() = passwordSite && !cookieMode

    val showSiteFormat: Boolean get() = isNew || isSite

    val formatLocked: Boolean get() = !isNew && isSite

    val siteLocked: Boolean get() = !isNew

    val showLoginChoice: Boolean get() = picksLogin && (isNew || passwordSite)

    val loginIsPassword: Boolean get() = passwordSite

    val showUser: Boolean get() = needsUser && !cookieMode

    val userLabel: String
        get() =
            builtIn
                ?.userName
                .orEmpty()
                .takeIf { !it.equals(SettingsSourceBuiltIn.USER_ID, ignoreCase = true) }
                .orEmpty()
                .replaceFirstChar { it.uppercase() }

    val showName: Boolean get() = passwordMode

    val nameLabel: String get() = keySite?.keyName.orEmpty()

    val nameHint: String get() = if (builtIn?.tradesPassword == true) "" else keySite?.keyWhere.orEmpty()

    val showSecret: Boolean get() = passwordMode && secretLabel.isNotEmpty()

    val secretLabel: String get() = keySite?.secondName.orEmpty()

    val secretHint: String get() = if (builtIn?.tradesPassword == true) keySite?.keyWhere.orEmpty() else ""

    val keyLabel: String get() = if (cookieMode || passwordMode) "" else keySite?.keyName.orEmpty()

    val keyHint: String get() = if (cookieMode || passwordMode) "" else keySite?.keyWhere.orEmpty()

    val experimental: Boolean get() = isSite && builtIn?.experimental == true

    val showAgent: Boolean get() = cookieMode

    val showProtocol: Boolean get() = !isSite

    val feedOnly: Boolean get() = isRss || (isSite && builtIn?.uses == FORMAT_RSS)

    val showSearchUse: Boolean get() = !feedOnly

    val showSeeders: Boolean get() = sendProtocol == PROTOCOL_TORRENT

    val showSeedGoal: Boolean get() = sendProtocol == PROTOCOL_TORRENT

    val showFreeleech: Boolean
        get() = if (isSite) builtIn?.marksFreeleech == true else format == FORMAT_TORZNAB && protocolName == PROTOCOL_TORRENT

    val sendProtocol: String get() = if (isSite) builtIn?.protocolName ?: protocolName else protocolName

    val keyKind: SettingsSourceKeyKind
        get() =
            when {
                cookieMode -> SettingsSourceKeyKind.COOKIE
                passwordMode -> SettingsSourceKeyKind.PASSWORD
                isSite && signIn == SettingsSourceSignIn.KEY ->
                    when {
                        builtIn?.takesToken == true -> SettingsSourceKeyKind.TOKEN
                        builtIn?.keyOrCookie == true || needsUser -> SettingsSourceKeyKind.PASSKEY
                        else -> SettingsSourceKeyKind.API_KEY
                    }
                isSite -> SettingsSourceKeyKind.NONE
                isRss && keySite?.signIn != SettingsSourceSignIn.KEY -> SettingsSourceKeyKind.NONE
                else -> SettingsSourceKeyKind.API_KEY
            }

    val addressHint: SettingsSourceAddressHint
        get() =
            when {
                isRss -> SettingsSourceAddressHint.RSS
                isSite && builtIn?.isTracker == true -> SettingsSourceAddressHint.TRACKER
                isSite -> SettingsSourceAddressHint.SITE
                else -> SettingsSourceAddressHint.FEED
            }

    fun withFormat(value: String): SettingsSourceForm =
        when {
            value == FORMAT_SITE -> copy(format = value, protocolName = builtIn?.protocolName ?: PROTOCOL_TORRENT)
            isSite -> copy(format = value, protocolName = PROTOCOL_TORRENT)
            else -> copy(format = value)
        }

    fun withSite(id: String): SettingsSourceForm {
        val chosen = sites.firstOrNull { it.id == id } ?: return this
        return copy(
            site = chosen.id,
            siteLogin = LOGIN_PASSKEY,
            siteSecret = "",
            apiKey = if (site == chosen.id) apiKey else "",
            protocolName = chosen.protocolName,
            url = chosen.url,
            name = if (name.isBlank() || name == builtIn?.name) chosen.name else name,
            kinds = chosen.kinds,
            gapMs = chosen.gapMs.toString(),
            searchesPerWindow = chosen.perHour.toString(),
            windowHours = "1",
            timeoutSeconds = SettingsSourcesLogic.formatNumber(chosen.timeoutMs / MILLIS),
        )
    }

    fun withLogin(value: String): SettingsSourceForm =
        if (value == siteLogin) this else copy(siteLogin = if (value == LOGIN_COOKIE) LOGIN_COOKIE else LOGIN_PASSKEY, apiKey = "")

    fun withTagText(text: String): SettingsSourceForm = copy(tags = cleanTags(text.split(',')))

    fun withKind(
        kind: String,
        on: Boolean,
    ): SettingsSourceForm = copy(kinds = if (on) (kinds + kind).distinct() else kinds.filter { it != kind })

    internal fun settled(
        downloaders: List<SettingsSourceDownloader>?,
        known: List<SettingsSourceBuiltIn> = sites,
    ): SettingsSourceForm = copy(sites = known).sent(downloaders)

    private fun sent(downloaders: List<SettingsSourceDownloader>?): SettingsSourceForm {
        if (downloaders == null) return this
        val known = downloaders.any { it.protocolName == sendProtocol && it.id == downloaderId }
        if (downloaderId <= 0 || known) return copy(sendGone = false)
        val gone = !isNew && sendProtocol == originalProtocol && downloaderId == originalDownloaderId
        return copy(downloaderId = 0, sendGone = gone)
    }

    fun sendTo(downloaders: List<SettingsSourceDownloader>?): List<SettingsSourceDownloader>? =
        downloaders?.filter { it.protocolName == sendProtocol }

    fun problems(): List<SettingsSourceProblem> {
        val out = mutableListOf<SettingsSourceProblem>()
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > NAME_LIMIT) out += SettingsSourceProblem.NAME
        when {
            !SettingsSourcesLogic.isWebAddress(url.trim()) -> out += SettingsSourceProblem.URL
            !isRss && url.contains('?') -> out += SettingsSourceProblem.URL_QUERY
        }
        if (priorityValue() == null) out += SettingsSourceProblem.PRIORITY
        if (intOf(minSeeders, 0, Int.MAX_VALUE) == null) out += SettingsSourceProblem.SEEDERS
        if (intOf(searchesPerWindow, 0, MAX_SEARCHES) == null) out += SettingsSourceProblem.SEARCHES
        if (windowSeconds() == null) out += SettingsSourceProblem.WINDOW
        if (intOf(gapMs, 0, MAX_GAP_MS) == null) out += SettingsSourceProblem.GAP
        if (timeoutMs() == null) out += SettingsSourceProblem.TIMEOUT
        if (!SettingsSourcesLogic.isProxy(proxy.trim())) out += SettingsSourceProblem.PROXY
        if (isSite && site.isEmpty()) out += SettingsSourceProblem.SITE
        if (passwordMode && siteUser.trim().length > SITE_NAME_MAX) out += SettingsSourceProblem.SITE_NAME
        if (showUser && (siteUser.trim().length > USER_MAX || !siteUser.trim().all { it in '0'..'9' })) {
            out += SettingsSourceProblem.SITE_USER
        }
        if (cookieMode && (siteAgent.trim().length > AGENT_MAX || siteAgent.any { it == '\n' || it == '\r' })) {
            out += SettingsSourceProblem.SITE_AGENT
        }
        if (codes(noLanguageLanguages).any { !LANGUAGE.matches(it) }) out += SettingsSourceProblem.LANGUAGES
        if (showSeedGoal) {
            if (seedRatio.isNotBlank() && ratioOf(seedRatio) == null) out += SettingsSourceProblem.SEED_RATIO
            if (seedMinutes(seedHours) == INVALID) out += SettingsSourceProblem.SEED_HOURS
            if (seedMinutes(packHours) == INVALID) out += SettingsSourceProblem.PACK_HOURS
            if (packRatio.isNotBlank() && ratioOf(packRatio) == null) out += SettingsSourceProblem.PACK_RATIO
        }
        return out
    }

    private fun ratioOf(text: String): Double? = SettingsSourcesLogic.number(text)?.takeIf { it in 0.0..MAX_SEED_RATIO }

    val canSave: Boolean get() = name.isNotBlank() && url.isNotBlank() && problems().isEmpty()

    internal fun body(): SettingsSourceInput {
        val rss = feedOnly
        val siteId = if (isSite) site else null
        val login =
            when {
                !picksLogin && !passwordSite -> null
                cookieMode -> LOGIN_COOKIE
                else -> LOGIN_PASSKEY
            }
        return SettingsSourceInput(
            name = name.trim(),
            format = format,
            site = siteId,
            siteLogin = login,
            siteAgent = if (cookieMode) siteAgent.trim() else null,
            siteUser = if (showUser || passwordMode) siteUser.trim() else null,
            siteSecret = siteSecret.takeIf { showSecret && it.isNotEmpty() },
            protocolName = sendProtocol,
            url = url.trim(),
            apiKey = apiKey,
            useFor = SettingsSourceUse(feed, if (rss) false else autoSearch, if (rss) false else handSearch),
            onlyIfEmpty = onlyIfEmpty && !rss,
            kinds = kinds,
            minSeeders = if (sendProtocol == PROTOCOL_TORRENT) intOf(minSeeders, 0, Int.MAX_VALUE) ?: 0 else 0,
            priority = priorityValue() ?: DEFAULT_PRIORITY,
            limits =
                SettingsSourceLimits(
                    searchesPerWindow = intOf(searchesPerWindow, 0, MAX_SEARCHES) ?: 0,
                    grabsPerWindow = grabsPerWindow,
                    windowSeconds = windowSeconds() ?: 0,
                    gapMs = intOf(gapMs, 0, MAX_GAP_MS) ?: 0,
                    timeoutMs = timeoutMs() ?: 0,
                    freeleechOnly = freeleechOnly && showFreeleech,
                    seedGoal = seedGoal().takeIf { hadSeedGoal || it != SettingsSourceSeedGoal() },
                ),
            allowLocalNetwork = allowLocalNetwork,
            proxy = proxy.trim(),
            proxyPassword = proxyPassword,
            proxyAllowLocalNetwork = proxyAllowLocalNetwork,
            tags = tags,
            multiLanguages = codes(multiLanguages),
            noLanguageLanguages = codes(noLanguageLanguages),
            downloaderId = downloaderId,
        )
    }

    private fun seedGoal(): SettingsSourceSeedGoal {
        if (!showSeedGoal) return SettingsSourceSeedGoal()
        val ratio = ratioOf(seedRatio)?.takeIf { it > 0 }
        val minutes = seedMinutes(seedHours).takeIf { it != INVALID && it > 0 }
        val pack = seedMinutes(packHours).takeIf { it != INVALID && it > 0 }
        return SettingsSourceSeedGoal(ratio, minutes, pack, ratioOf(packRatio)?.takeIf { it > 0 })
    }

    private fun seedMinutes(text: String): Int {
        if (text.isBlank()) return 0
        val hours = SettingsSourcesLogic.number(text) ?: return INVALID
        val minutes = (hours * MINUTES_PER_HOUR).roundToLong()
        return if (hours < 0 || minutes > MAX_SEED_MINUTES) {
            INVALID
        } else if (hours == 0.0) {
            0
        } else {
            maxOf(1L, minutes).toInt()
        }
    }

    private fun priorityValue(): Int? {
        val n = intOf(priority, 0, MAX_PRIORITY) ?: return null
        return if (n == 0) DEFAULT_PRIORITY else n
    }

    private fun windowSeconds(): Int? {
        val hours = SettingsSourcesLogic.number(windowHours) ?: return null
        val seconds = (hours * SECONDS_PER_HOUR).roundToLong()
        return if (hours < 0 || seconds > MAX_WINDOW_SECONDS) null else seconds.toInt()
    }

    private fun timeoutMs(): Int? {
        val seconds = SettingsSourcesLogic.number(timeoutSeconds) ?: return null
        val ms = (seconds * MILLIS).roundToLong()
        return if (seconds < 0 || ms > MAX_TIMEOUT_MS) null else ms.toInt()
    }

    companion object {
        const val FORMAT_TORZNAB = "torznab"
        const val FORMAT_NEWZNAB = "newznab"
        const val FORMAT_RSS = "rss"
        const val FORMAT_SITE = "site"
        const val PROTOCOL_TORRENT = "torrent"
        const val PROTOCOL_USENET = "usenet"
        const val LOGIN_PASSKEY = "passkey"
        const val LOGIN_COOKIE = "cookie"
        const val NAME_LIMIT = 80
        const val DEFAULT_PRIORITY = 25
        const val MAX_PRIORITY = 50
        const val MAX_SEARCHES = 10000
        const val MAX_GAP_MS = 600000
        const val MAX_TIMEOUT_MS = 300000
        const val MAX_WINDOW_SECONDS = 7 * 86400
        const val USER_MAX = 20
        const val SITE_NAME_MAX = 200
        const val AGENT_MAX = 500
        const val MAX_SEED_RATIO = 1000.0
        const val MAX_SEED_MINUTES = 525_600L
        private const val INVALID = -1
        private const val MINUTES_PER_HOUR = 60.0
        val ALL_KINDS: List<String> = listOf("movie", "tv", "music")
        private const val SECONDS_PER_HOUR = 3600.0
        private const val MILLIS = 1000.0
        private val LANGUAGE = Regex("[a-z]{2,3}")

        fun blank(): SettingsSourceForm = SettingsSourceForm()

        fun from(s: SourceRef): SettingsSourceForm =
            SettingsSourceForm(
                id = s.id,
                isNew = false,
                name = s.name,
                format = if (s.format == "bridge") FORMAT_TORZNAB else s.format,
                site = s.site,
                namedSite = s.namedSite,
                siteUser = s.siteUser,
                siteSecret = s.siteSecret,
                siteLogin = if (s.siteLogin == LOGIN_COOKIE) LOGIN_COOKIE else LOGIN_PASSKEY,
                siteAgent = s.siteAgent,
                protocolName = s.protocolName,
                url = s.url,
                apiKey = s.apiKey,
                feed = s.useFor.feed,
                autoSearch = s.useFor.autoSearch,
                handSearch = s.useFor.handSearch,
                onlyIfEmpty = s.onlyIfEmpty,
                freeleechOnly = s.limits.freeleechOnly,
                grabsPerWindow = s.limits.grabsPerWindow,
                kinds = s.kinds,
                minSeeders = (s.minSeeders ?: 0).toString(),
                priority = s.priority.toString(),
                searchesPerWindow = s.limits.searchesPerWindow.toString(),
                windowHours =
                    if (s.limits.windowSeconds >
                        0
                    ) {
                        SettingsSourcesLogic.formatNumber(s.limits.windowSeconds / SECONDS_PER_HOUR)
                    } else {
                        "1"
                    },
                gapMs = s.limits.gapMs.toString(),
                seedRatio =
                    s.limits.seedGoal
                        ?.ratio
                        ?.let { SettingsSourcesLogic.formatNumber(it) }
                        .orEmpty(),
                seedHours = hoursOf(s.limits.seedGoal?.minutes),
                packHours = hoursOf(s.limits.seedGoal?.packMinutes),
                packRatio =
                    s.limits.seedGoal
                        ?.packRatio
                        ?.let { SettingsSourcesLogic.formatNumber(it) }
                        .orEmpty(),
                timeoutSeconds = if (s.limits.timeoutMs > 0) SettingsSourcesLogic.formatNumber(s.limits.timeoutMs / MILLIS) else "30",
                allowLocalNetwork = s.allowLocalNetwork,
                proxy = s.proxy,
                proxyPassword = s.proxyPassword,
                proxyAllowLocalNetwork = s.proxyAllowLocalNetwork,
                tags = s.tags,
                multiLanguages = s.multiLanguages.joinToString(", "),
                noLanguageLanguages = s.noLanguageLanguages.joinToString(", "),
                downloaderId = s.downloaderId,
                originalProtocol = s.protocolName,
                originalDownloaderId = s.downloaderId,
                hadSeedGoal = s.limits.seedGoal != null,
            )

        private fun hoursOf(minutes: Int?): String {
            if (minutes == null || minutes <= 0) return ""
            return SettingsSourcesLogic.formatNumber((minutes / MINUTES_PER_HOUR * 100).roundToInt() / 100.0)
        }

        fun codes(text: String): List<String> =
            text
                .split(Regex("[\\s,;]+"))
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }

        fun cleanTags(tags: List<String>): List<String> = LibraryLogic.cleanTags(tags)

        private fun intOf(
            text: String,
            min: Int,
            max: Int,
        ): Int? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return 0.takeIf { it in min..max }
            val n = SettingsSourcesLogic.number(trimmed) ?: return null
            if (n != n.roundToInt().toDouble() || n < min || n > max) return null
            return n.roundToInt()
        }
    }
}
