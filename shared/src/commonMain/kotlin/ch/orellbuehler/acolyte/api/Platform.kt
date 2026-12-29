package ch.orellbuehler.acolyte.api

import ch.orellbuehler.acolyte.tls.TlsTrust
import io.ktor.client.engine.HttpClientEngine

internal expect fun platformEngine(trust: TlsTrust = TlsTrust()): HttpClientEngine

internal expect fun deviceLanguage(): String

internal expect val platformName: String

internal expect val platformHasAiApps: Boolean
