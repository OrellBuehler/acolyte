import Foundation

enum MyLanguages {
    static let codes: [String] = (
        "en es pt-br fr de ru uk zh-cn ja ko hi ar it nl pl tr pt-pt sv nb da fi cs hu el he ro id vi th zh-tw fa bg sk ca ms sr hr " +
            "lt fil bn et lv is ta"
    ).split(separator: " ").map { String($0) }

    nonisolated static func identifier(_ code: String) -> String {
        let parts = code.split(separator: "-").map { String($0) }
        guard parts.count == 2 else { return code }
        return parts[0] + "-" + parts[1].uppercased()
    }

    nonisolated static func nativeName(_ code: String) -> String {
        let id = identifier(code)
        let name = Locale(identifier: id).localizedString(forIdentifier: id) ?? code
        return name.prefix(1).uppercased() + String(name.dropFirst())
    }

    nonisolated static func localName(_ code: String) -> String {
        Locale.current.localizedString(forIdentifier: identifier(code)) ?? code
    }
}

enum PeoplePresetKind: String, CaseIterable, Identifiable, Hashable, Sendable {
    case admin
    case manager
    case member
    case kid
    case custom

    var id: Self { self }
}

enum PeopleRules {
    static let perms: [String] = [
        "ask", "ask_four_k", "auto_approve", "auto_approve_shows", "auto_approve_four_k", "approve", "manage_library", "settings",
        "save_files"
    ]
    private nonisolated static let autoKinds: [String] = ["auto_approve", "auto_approve_shows"]
    static let ratings: [String] = ["G", "PG", "PG-13", "R"]

    nonisolated static func ratingForShows(_ rating: String) -> String {
        switch rating {
        case "G": "TV-G"
        case "PG": "TV-PG"
        case "PG-13": "TV-14"
        case "R": "TV-MA"
        default: ""
        }
    }

    nonisolated static func presetPerms(_ preset: PeoplePresetKind) -> [String] {
        switch preset {
        case .admin: ["ask", "ask_four_k", "auto_approve", "auto_approve_shows", "approve", "manage_library", "settings"]
        case .manager: ["ask", "ask_four_k", "auto_approve", "auto_approve_shows", "approve", "manage_library"]
        case .member, .kid: ["ask"]
        case .custom: []
        }
    }

    nonisolated static func tick(_ list: Set<String>, _ perm: String, on: Bool) -> Set<String> {
        var next = list
        if on {
            next.insert(perm)
        } else {
            next.remove(perm)
        }
        let lastKind = autoKinds.contains(perm) && !autoKinds.contains(where: { next.contains($0) })
        if !on && (perm == "ask_four_k" || lastKind) {
            next.remove("auto_approve_four_k")
        }
        if on && perm == "auto_approve_four_k" { next.formUnion(needs(next, perm)) }
        return next
    }

    nonisolated static func needs(_ list: Set<String>, _ perm: String) -> [String] {
        guard perm == "auto_approve_four_k" else { return [] }
        let missing: [String] = list.contains("ask_four_k") ? [] : ["ask_four_k"]
        return autoKinds.contains(where: { list.contains($0) }) ? missing : missing + autoKinds
    }

    nonisolated static func presetRating(_ preset: PeoplePresetKind) -> String {
        preset == .kid ? "PG" : ""
    }

    nonisolated static func preset(perms: [String], rating: String) -> PeoplePresetKind {
        let wanted = Set(perms)
        for candidate in [PeoplePresetKind.admin, .manager, .member, .kid]
        where Set(presetPerms(candidate)) == wanted && presetRating(candidate) == rating {
            return candidate
        }
        return .custom
    }
}

enum MyProfileSavedKind: String, Hashable, Sendable {
    case name
    case picture
    case pictureRemoved = "pictureremoved"
    case language
    case opensOn = "openson"
    case alerts
    case unfollowed
}

enum MyProfileProblemKind: String, Hashable, Sendable {
    case nameInvalid = "nameinvalid"
    case pictureTooBig = "picturetoobig"
    case pictureEmpty = "pictureempty"
}

struct MyFollowInfo: Identifiable, Hashable, Sendable {
    let id: String
    let name: String
    let year: Int
    let kind: String
    let artist: String
}

struct MyProfileInfo: Hashable, Sendable {
    let load: LoadInfo
    let displayName: String
    let username: String
    let language: String
    let opensOn: String
    let email: String
    let discordId: String
    let newEpisodes: Bool
    let follows: [MyFollowInfo]
    let followsOn: Bool
    let busy: Bool
    let saved: MyProfileSavedKind?
    let problem: MyProfileProblemKind?
    let actionError: ErrorInfo?

    static let initial = MyProfileInfo(
        load: .loading,
        displayName: "",
        username: "",
        language: "",
        opensOn: "",
        email: "",
        discordId: "",
        newEpisodes: true,
        follows: [],
        followsOn: false,
        busy: false,
        saved: nil,
        problem: nil,
        actionError: nil
    )
}

enum MySecurityNoticeKind: String, Hashable, Sendable {
    case passwordChanged = "passwordchanged"
    case passwordSet = "passwordset"
    case twoFactorOff = "twofactoroff"
    case codesRenewed = "codesrenewed"
    case plexLinked = "plexlinked"
    case plexUnlinked = "plexunlinked"
    case mediaLinked = "medialinked"
    case mediaUnlinked = "mediaunlinked"
    case ssoUnlinked = "ssounlinked"
}

enum MySecurityProblemKind: String, Hashable, Sendable {
    case passwordShort = "passwordshort"
    case passwordsDiffer = "passwordsdiffer"
    case codeInvalid = "codeinvalid"
    case plexTimeout = "plextimeout"
}

struct MyTwoFactorSetupInfo: Hashable, Sendable {
    let secret: String
    let uri: String
    let qr: [String]
}

struct MyMediaServerInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let name: String
    let kind: String
}

struct MyMediaLinkInfo: Hashable, Sendable {
    let provider: String
    let name: String
}

struct MySsoLinkInfo: Identifiable, Hashable, Sendable {
    let kind: String
    let issuer: String
    let name: String

    var id: String { kind + "|" + issuer }
}

struct MySecurityInfo: Hashable, Sendable {
    let load: LoadInfo
    let setup: MyTwoFactorSetupInfo?
    let backupCodes: [String]
    let plexLinked: Bool
    let plexName: String
    let plexURL: URL?
    let servers: [MyMediaServerInfo]
    let mediaLinks: [MyMediaLinkInfo]
    let sso: [MySsoLinkInfo]
    let busy: Bool
    let notice: MySecurityNoticeKind?
    let noticeText: String
    let problem: MySecurityProblemKind?
    let error: ErrorInfo?
    let minPasswordLength: Int

    static let initial = MySecurityInfo(
        load: .loading,
        setup: nil,
        backupCodes: [],
        plexLinked: false,
        plexName: "",
        plexURL: nil,
        servers: [],
        mediaLinks: [],
        sso: [],
        busy: false,
        notice: nil,
        noticeText: "",
        problem: nil,
        error: nil,
        minPasswordLength: 8
    )

    func mediaLink(_ kind: String) -> MyMediaLinkInfo? {
        mediaLinks.first { $0.provider == kind }
    }
}

struct MySessionInfo: Identifiable, Hashable, Sendable {
    let id: String
    let device: String
    let createdAt: Date?
    let lastUsedAt: Date?
    let current: Bool
}

struct MyAppSignInInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let device: String
    let createdAt: Date?
    let lastUsedAt: Date?
    let expiresAt: Date?
}

struct MyDevicesInfo: Hashable, Sendable {
    let load: LoadInfo
    let sessions: [MySessionInfo]
    let appSignIns: [MyAppSignInInfo]
    let hasOthers: Bool
    let busy: Bool
    let ended: Int?
    let removedApp: String?
    let actionError: ErrorInfo?

    static let initial = MyDevicesInfo(
        load: .loading,
        sessions: [],
        appSignIns: [],
        hasOthers: false,
        busy: false,
        ended: nil,
        removedApp: nil,
        actionError: nil
    )
}

enum PeopleNoticeKind: String, Hashable, Sendable {
    case inviteRevoked = "inviterevoked"
    case inviteRemoved = "inviteremoved"
    case saved
    case turnedOff = "turnedoff"
    case turnedOn = "turnedon"
    case passwordSet = "passwordset"
    case twoFactorReset = "twofactorreset"
    case deleted
    case ssoUnlinked = "ssounlinked"
    case mediaLinked = "medialinked"
    case mediaUnlinked = "mediaunlinked"
    case newPeopleSaved = "newpeoplesaved"
    case newPeopleApplied = "newpeopleapplied"
}

enum PeopleProblemKind: String, Hashable, Sendable {
    case invalidDays = "invaliddays"
    case invalidUses = "invaliduses"
    case passwordShort = "passwordshort"
}

enum PeopleInviteStateKind: String, Hashable, Sendable {
    case open
    case used
    case ended
}

struct PeopleLinkInfo: Hashable, Sendable {
    let provider: String
    let name: String
}

struct PeopleFolderChoiceInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let name: String
}

struct PeopleFolderPickInfo: Identifiable, Hashable, Sendable {
    let kind: String
    let chosen: Int64
    let options: [PeopleFolderChoiceInfo]

    var id: String { kind }
}

struct PeopleUserInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let name: String
    let role: RoleKind
    let off: Bool
    let offReason: String
    let twoFactor: Bool
    let hasPassword: Bool
    let links: [PeopleLinkInfo]
    let sso: [MySsoLinkInfo]
    let avatar: String?
    let lastSeen: Date?
    let maxRating: String
    let perms: [String]
    let mayChange: Bool
    let maySeeDevices: Bool
    let isKid: Bool
    let preset: PeoplePresetKind
    let folders: [PeopleFolderPickInfo]

    func link(_ provider: String) -> PeopleLinkInfo? {
        links.first { $0.provider == provider }
    }
}

struct PeopleInviteInfo: Identifiable, Hashable, Sendable {
    let id: String
    let role: String
    let perms: [String]
    let note: String
    let createdBy: String
    let createdAt: Date?
    let expiresAt: Date?
    let usedAt: Date?
    let usedBy: String
    let maxRating: String
    let maxUses: Int
    let uses: Int
    let joined: [String]
    let neverExpires: Bool
    let mediaServer: Int64
    let mediaServerName: String
    let state: PeopleInviteStateKind
}

struct PeopleFreshInfo: Hashable, Sendable {
    let url: String
    let singleUse: Bool
}

struct PeopleNoWayInInfo: Hashable, Sendable {
    let userId: Int64
    let userName: String
    let link: MySsoLinkInfo
}

struct PeopleServerAccountInfo: Identifiable, Hashable, Sendable {
    let id: String
    let name: String
    let takenBy: Int64
    let takenName: String
}

struct PeopleServerInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let name: String
    let kind: String
    let accounts: [PeopleServerAccountInfo]
    let failed: Bool
}

struct PeopleOwnerServerInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let name: String
    let kind: String
    let account: String
    let failed: Bool
}

struct PeopleInviteLibraryInfo: Identifiable, Hashable, Sendable {
    let id: String
    let name: String
}

struct PeopleInviteServerInfo: Identifiable, Hashable, Sendable {
    let id: Int64
    let name: String
    let libraries: [PeopleInviteLibraryInfo]
    let failed: Bool
}

struct PeopleInviteDraftInfo: Hashable, Sendable {
    let admin: Bool
    let perms: [String]
    let rating: String
    let note: String
    let days: Int
    let maxUses: Int
    let mediaServer: Int64
    let mediaLibraries: [String]
}

struct PeopleNewPeopleInfo: Hashable, Sendable {
    let options: [String]
    let draft: [String]
    let toChange: Int
    let dirty: Bool
    let canEdit: Bool
    let canApply: Bool
    let saved: [String]
}

struct PeopleListInfo: Hashable, Sendable {
    let load: LoadInfo
    let users: [PeopleUserInfo]
    let invites: [PeopleInviteInfo]
    let viewerId: Int64
    let viewerOwner: Bool
    let grantable: [String]
    let busy: Bool
    let fresh: PeopleFreshInfo?
    let notice: PeopleNoticeKind?
    let noticeName: String
    let noticeCount: Int
    let problem: PeopleProblemKind?
    let actionError: ErrorInfo?
    let noWayIn: PeopleNoWayInInfo?
    let servers: [PeopleServerInfo]
    let ownerServers: [PeopleOwnerServerInfo]
    let inviteServers: [PeopleInviteServerInfo]
    let minPasswordLength: Int
    let newPeople: PeopleNewPeopleInfo?

    static let initial = PeopleListInfo(
        load: .loading,
        users: [],
        invites: [],
        viewerId: 0,
        viewerOwner: false,
        grantable: [],
        busy: false,
        fresh: nil,
        notice: nil,
        noticeName: "",
        noticeCount: 0,
        problem: nil,
        actionError: nil,
        noWayIn: nil,
        servers: [],
        ownerServers: [],
        inviteServers: [],
        minPasswordLength: 8,
        newPeople: nil
    )

    func user(_ id: Int64) -> PeopleUserInfo? {
        users.first { $0.id == id }
    }
}

struct AiConnectInfo: Hashable, Sendable {
    let load: LoadInfo
    let valid: Bool
    let clientName: String
    let returnsTo: String
    let local: Bool
    let nameVerified: Bool
    let enabled: Bool
    let denyURL: URL?
    let mayAllow: Bool
    let canAllow: Bool
    let busy: Bool
    let redirect: URL?
    let error: ErrorInfo?

    static let initial = AiConnectInfo(
        load: .loading,
        valid: true,
        clientName: "",
        returnsTo: "",
        local: false,
        nameVerified: false,
        enabled: false,
        denyURL: nil,
        mayAllow: false,
        canAllow: false,
        busy: false,
        redirect: nil,
        error: nil
    )
}

extension AccountInfo {
    var canChangeSettings: Bool {
        role == .owner || permissions.contains("settings")
    }

    var mayConnectAiApps: Bool {
        aiAppsAvailable && canChangeSettings
    }

    var mayApproveAiActions: Bool {
        mayConnectAiApps && usesCookies
    }
}
