import Foundation
import Security

typealias ServerTrustAnswer = (disposition: URLSession.AuthChallengeDisposition, credential: URLCredential?)

enum ServerTrust {
    static func answer(_ challenge: URLAuthenticationChallenge) -> ServerTrustAnswer {
        let space = challenge.protectionSpace
        guard space.authenticationMethod == NSURLAuthenticationMethodServerTrust,
            let trust = space.serverTrust,
            let leaf = (SecTrustCopyCertificateChain(trust) as? [SecCertificate])?.first
        else {
            return (.performDefaultHandling, nil)
        }
        let deviceTrusted = SecTrustEvaluateWithError(trust, nil)
        let der = SecCertificateCopyData(leaf) as Data
        if SDKClient.shared.acceptsCertificate(host: space.host, port: space.port, certificate: der, deviceTrusted: deviceTrusted) {
            return (.useCredential, URLCredential(trust: trust))
        }
        return deviceTrusted ? (.cancelAuthenticationChallenge, nil) : (.performDefaultHandling, nil)
    }
}

final class ServerTrustDelegate: NSObject, URLSessionDelegate, @unchecked Sendable {
    func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge) async -> (URLSession.AuthChallengeDisposition, URLCredential?) {
        let answer = ServerTrust.answer(challenge)
        return (answer.disposition, answer.credential)
    }
}
