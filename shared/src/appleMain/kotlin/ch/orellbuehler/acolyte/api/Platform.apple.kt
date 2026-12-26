package ch.orellbuehler.acolyte.api

import ch.orellbuehler.acolyte.tls.TlsTrust
import ch.orellbuehler.acolyte.tls.answerServerTrust
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages

internal actual fun platformEngine(trust: TlsTrust): HttpClientEngine =
    Darwin.create {
        configureSession {
            setHTTPShouldSetCookies(false)
            setHTTPCookieStorage(null)
        }
        handleChallenge { _, _, challenge, completionHandler ->
            answerServerTrust(trust, challenge, completionHandler)
        }
    }

internal actual fun deviceLanguage(): String = (NSLocale.preferredLanguages.firstOrNull() as? String ?: "en").lowercase()

internal actual val platformHasAiApps: Boolean = false
