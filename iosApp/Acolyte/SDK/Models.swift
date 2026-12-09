import Foundation

enum SectionID: String, CaseIterable, Hashable, Sendable, Identifiable {
    case home
    case explore
    case library
    case search
    case popular
    case movies
    case shows
    case music
    case stats
    case downloads
    case calendar
    case requests
    case history
    case health
    case people
    case settings
    case account

    var id: String { rawValue }
}

enum SectionGroupID: String, Hashable, Sendable {
    case discover
    case library
    case yours
    case activity
    case system
    case you
}

enum MoreTabKind: Hashable, Sendable {
    case more
    case manage
}

struct MoreGroupInfo: Identifiable, Hashable, Sendable {
    let group: SectionGroupID
    let sections: [SectionID]

    var id: SectionGroupID { group }
}

enum RoleKind: String, Hashable, Sendable {
    case owner
    case admin
    case member
    case unknown
}

enum MethodKind: String, Hashable, Sendable {
    case password
    case mediaServer = "mediaserver"
    case apiKey = "apikey"
}

enum LiveState: String, Hashable, Sendable {
    case off
    case connecting
    case live
    case reconnecting
}

struct AccountInfo: Hashable, Sendable {
    let serverURL: String
    let serverName: String
    let method: MethodKind
    let userId: Int64
    let userName: String
    let displayName: String
    let role: RoleKind
    let permissions: [String]
    let serverVersion: String?
    let avatarPath: String?
    let mustSetUpTwoFactor: Bool
    let isKid: Bool
    let isManager: Bool
    let safeMode: Bool
    let tabs: [SectionID]
    let moreTab: MoreTabKind
    let moreGroups: [MoreGroupInfo]
    let twoFactor: Bool
    let hasPassword: Bool
    let authMethod: String
    let via: String
    let setupOpen: Bool
    let setupSkipped: Bool
    let aiAppsAvailable: Bool
    let usesCookies: Bool
    let opening: SectionID
    let openingTab: Int
    let openingPushed: SectionID?
    let opensOnChoices: [OpensOnKind]
}

enum OpensOnKind: String, CaseIterable, Hashable, Sendable, Identifiable {
    case home
    case explore
    case popular
    case library

    var id: String { rawValue }
}

enum SessionSnapshot: Hashable, Sendable {
    case restoring
    case signedOut(lastServer: String?, lastUser: String?, expired: Bool)
    case signedIn(AccountInfo)
}

enum ErrorKind: String, Hashable, Sendable {
    case offline
    case timeout
    case tls
    case unauthorized
    case forbidden
    case notFound = "notfound"
    case badRequest = "badrequest"
    case conflict
    case partOff = "partoff"
    case handsOff = "handsoff"
    case reauth
    case rateLimited = "ratelimited"
    case server
    case invalidResponse = "invalidresponse"
    case unknown
}

struct ErrorInfo: Hashable, Sendable {
    let kind: ErrorKind
    let status: Int
    let message: String
    let retryAfter: Int?

    static let unknown = ErrorInfo(kind: .unknown, status: 0, message: "", retryAfter: nil)
}

enum LoadPhase: String, Hashable, Sendable {
    case loading
    case ready
    case failed
}

struct LoadInfo: Hashable, Sendable {
    let phase: LoadPhase
    let refreshing: Bool
    let error: ErrorInfo?

    static let loading = LoadInfo(phase: .loading, refreshing: false, error: nil)
}

enum ToneKind: String, Hashable, Sendable {
    case ok
    case wait
    case fail
    case info
    case idle
}

enum ImageSizeKind: Hashable, Sendable {
    case thumb
    case poster
    case posterLarge
    case backdrop
    case hero
    case original
}

struct ImageRequestInfo: Hashable, Sendable {
    let url: URL
    let headers: [String: String]
}

struct PlaceholderInfo: Hashable, Sendable {
    let text: String
    let hue: Double
}

enum SignInStepKind: String, Hashable, Sendable {
    case server
    case credentials
    case twoFactor = "twofactor"
    case setup
    case resetCode = "resetcode"
    case resetPassword = "resetpassword"
    case done
}

enum SignInWayKind: String, Hashable, Sendable, Identifiable {
    case password
    case jellyfin
    case emby
    case silo
    case plex
    case oidc
    case forwardAuth = "forwardauth"

    var id: Self { self }
}

enum SignInErrorKind: String, Hashable, Sendable {
    case invalidAddress = "invalidaddress"
    case unreachable
    case tls
    case notHolyArrs = "notholyarrs"
    case needsSetup = "needssetup"
    case hostRefused = "hostrefused"
    case wrongCredentials = "wrongcredentials"
    case wrongCode = "wrongcode"
    case signInEnded = "signinended"
    case keyRejected = "keyrejected"
    case notAllowed = "notallowed"
    case wayOff = "wayoff"
    case rateLimited = "ratelimited"
    case invalidName = "invalidname"
    case passwordShort = "passwordshort"
    case nameTaken = "nametaken"
    case ownerExists = "ownerexists"
    case plexTimeout = "plextimeout"
    case resetCodeWrong = "resetcodewrong"
    case inviteGone = "invitegone"
    case linked
    case cookieLost = "cookielost"
    case server
}

struct SignInErrorInfo: Hashable, Sendable {
    let kind: SignInErrorKind
    let retryAfter: Int?
}

struct CertificateDetails: Hashable, Sendable, Identifiable {
    let host: String
    let port: Int
    let sha256: String
    let subject: String
    let issuer: String
    let notBefore: Date?
    let notAfter: Date?
    let selfSigned: Bool
    let expired: Bool
    let notYetValid: Bool
    let nameMismatch: Bool
    let deviceTrusted: Bool
    let changed: Bool
    let previousSha256: String
    let previouslyValid: Bool

    var id: String { sha256 }
    var origin: String { port == 443 ? host : "\(host):\(port)" }
}

struct SignInInfo: Hashable, Sendable {
    let step: SignInStepKind
    let serverInput: String
    let serverName: String
    let ways: [SignInWayKind]
    let otherWays: [SignInWayKind]
    let userName: String
    let hostRefused: String?
    let minPasswordLength: Int
    let configUnmapped: Bool
    let ownerReset: Bool
    let ownerResetEnv: Bool
    let resetCodeMade: Bool
    let resetName: String
    let plexURL: URL?
    let busy: Bool
    let error: SignInErrorInfo?
    let certificate: CertificateDetails?
    let plainHttp: Bool
    let discreet: Bool

    static let initial = SignInInfo(
        step: .server,
        serverInput: "",
        serverName: "",
        ways: [.password],
        otherWays: [],
        userName: "",
        hostRefused: nil,
        minPasswordLength: 8,
        configUnmapped: false,
        ownerReset: false,
        ownerResetEnv: false,
        resetCodeMade: false,
        resetName: "",
        plexURL: nil,
        busy: false,
        error: nil,
        certificate: nil,
        plainHttp: false,
        discreet: false
    )
}
