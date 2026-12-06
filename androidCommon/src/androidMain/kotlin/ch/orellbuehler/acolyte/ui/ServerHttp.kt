package ch.orellbuehler.acolyte.ui

import ch.orellbuehler.acolyte.AcolyteSdk
import ch.orellbuehler.acolyte.tls.serverTls
import okhttp3.OkHttpClient

fun OkHttpClient.Builder.honoringServerTrust(sdk: AcolyteSdk): OkHttpClient.Builder {
    val tls = sdk.serverTls()
    return sslSocketFactory(tls.socketFactory, tls.trustManager).hostnameVerifier(tls.hostnameVerifier)
}
