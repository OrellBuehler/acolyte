package ch.orellbuehler.acolyte.ui

import ch.orellbuehler.acolyte.AcolyteSdk
import ch.orellbuehler.acolyte.tls.honoringServerTrust
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.WeakHashMap

class ServerCalls(
    private val sdk: AcolyteSdk,
    private val configure: (OkHttpClient.Builder) -> Unit = {},
) : Call.Factory {
    private class Built(
        val epoch: Long,
        val client: OkHttpClient,
    )

    @Volatile
    private var built: Built? = null

    private fun current(): OkHttpClient {
        val epoch = sdk.trustEpoch
        built?.takeIf { it.epoch == epoch }?.let { return it.client }
        synchronized(this) {
            built?.takeIf { it.epoch == epoch }?.let { return it.client }
            built?.client?.let {
                it.dispatcher.cancelAll()
                it.connectionPool.evictAll()
            }
            val client =
                OkHttpClient
                    .Builder()
                    .also(configure)
                    .honoringServerTrust(sdk)
                    .build()
            built = Built(epoch, client)
            return client
        }
    }

    override fun newCall(request: Request): Call = current().newCall(request)

    companion object {
        private val shared = WeakHashMap<AcolyteSdk, ServerCalls>()

        fun forSdk(sdk: AcolyteSdk): ServerCalls = synchronized(shared) { shared.getOrPut(sdk) { ServerCalls(sdk) } }
    }
}
