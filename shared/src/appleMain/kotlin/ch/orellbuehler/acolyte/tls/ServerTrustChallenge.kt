package ch.orellbuehler.acolyte.tls

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UnsafeNumber
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.*
import platform.Security.SecCertificateCopyData
import platform.Security.SecTrustEvaluateWithError
import platform.Security.SecTrustGetCertificateAtIndex
import platform.Security.SecTrustGetCertificateCount
import platform.Security.SecTrustRef

@OptIn(ExperimentalForeignApi::class, UnsafeNumber::class)
internal fun answerServerTrust(
    trust: TlsTrust,
    challenge: NSURLAuthenticationChallenge,
    completionHandler: (NSURLSessionAuthChallengeDisposition, NSURLCredential?) -> Unit,
) {
    val space = challenge.protectionSpace
    val serverTrust = space.serverTrust
    if (space.authenticationMethod != NSURLAuthenticationMethodServerTrust || serverTrust == null) {
        completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
        return
    }
    val leaf = leafCertificate(serverTrust)
    val deviceTrusted = SecTrustEvaluateWithError(serverTrust, null)
    if (leaf != null && trust.evaluate(space.host, space.port.toInt(), leaf, deviceTrusted)) {
        completionHandler(NSURLSessionAuthChallengeUseCredential, NSURLCredential.credentialForTrust(serverTrust))
    } else {
        completionHandler(NSURLSessionAuthChallengeCancelAuthenticationChallenge, null)
    }
}

@OptIn(ExperimentalForeignApi::class, UnsafeNumber::class)
private fun leafCertificate(trust: SecTrustRef): ByteArray? {
    if (SecTrustGetCertificateCount(trust) < 1) return null
    val certificate = SecTrustGetCertificateAtIndex(trust, 0) ?: return null
    val data = SecCertificateCopyData(certificate) ?: return null
    val bytes = CFBridgingRelease(data) as? NSData ?: return null
    val out = ByteArray(bytes.length.toInt())
    if (out.isEmpty()) return out
    out.usePinned { pinned -> platform.posix.memcpy(pinned.addressOf(0), bytes.bytes, bytes.length) }
    return out
}
