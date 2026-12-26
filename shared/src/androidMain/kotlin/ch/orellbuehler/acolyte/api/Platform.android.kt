package ch.orellbuehler.acolyte.api

import ch.orellbuehler.acolyte.tls.ServerTls
import ch.orellbuehler.acolyte.tls.TlsTrust
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import java.util.Locale

internal actual fun platformEngine(trust: TlsTrust): HttpClientEngine =
    OkHttp.create {
        config {
            ServerTls(trust).applyTo(this)
        }
    }

internal actual fun deviceLanguage(): String = Locale.getDefault().toLanguageTag().lowercase()

internal actual val platformName: String = "Android"

internal actual val platformHasAiApps: Boolean = true
