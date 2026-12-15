import SwiftUI

struct TVRootView: View {
    @Environment(TVAppModel.self) private var model
    @Environment(\.scenePhase) private var scenePhase

    private var signedIn: Bool {
        if case .signedIn = model.session { return true }
        return false
    }

    var body: some View {
        ZStack {
            Theme.background.ignoresSafeArea()
            switch model.session {
            case .restoring:
                TVBrandMark(size: 160)
            case let .signedOut(_, _, expired):
                TVSignInView(expired: expired)
                    .transition(.opacity)
            case let .signedIn(account):
                TVMainTabs(account: account)
                    .transition(.opacity)
            }
        }
        .animation(.smooth(duration: 0.3), value: model.session)
        .tint(Theme.accent)
        .preferredColorScheme(.dark)
        .fullScreenCover(item: Binding(get: { signedIn ? model.certificate : nil }, set: { _ in })) { certificate in
            TVCertificateView(
                info: certificate,
                trust: { model.trustCertificate(certificate.sha256) },
                decline: { model.dismissCertificate(certificate.sha256) },
                forget: model.forgetServer
            )
            .onDisappear { model.dismissCertificate(certificate.sha256) }
        }
        .task {
            await model.start()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                model.foreground()
            }
        }
    }
}

struct TVBrandMark: View {
    var size: CGFloat = 120

    var body: some View {
        Image("BrandMark")
            .resizable()
            .scaledToFit()
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: size * 0.22, style: .continuous))
            .accessibilityHidden(true)
    }
}

struct TVMainTabs: View {
    let account: AccountInfo
    @State private var tabs: TVTabSelection

    init(account: AccountInfo) {
        self.account = account
        let start = TVSections.tabs(for: account).contains(account.opening) ? account.opening : .home
        _tabs = State(initialValue: TVTabSelection(start))
    }

    var body: some View {
        TabView(selection: Binding(get: { tabs.value }, set: { tabs.value = $0 })) {
            ForEach(TVSections.tabs(for: account)) { section in
                Tab(value: section, role: section == .search ? .search : nil) {
                    TVTabHost(account: account, tabs: tabs) {
                        TVSectionScreen(section: section, account: account)
                    }
                } label: {
                    TVTabLabel(section: section)
                }
            }
        }
    }
}

struct TVTabLabel: View {
    let section: SectionID

    var body: some View {
        if section == .settings || section == .search {
            Image(systemName: section.symbol)
                .accessibilityLabel(section.title)
        } else {
            Text(section.title)
        }
    }
}
