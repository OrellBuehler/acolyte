import SwiftUI

struct RootView: View {
    @Environment(AppModel.self) private var model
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
                BrandMark()
            case let .signedOut(_, _, expired):
                ConnectView(expired: expired)
                    .transition(.opacity)
            case let .signedIn(account):
                if account.setupOpen && account.role == .owner {
                    FirstRunView()
                        .transition(.opacity)
                } else {
                    MainTabs(account: account)
                        .transition(.opacity)
                }
            }
        }
        .animation(.smooth(duration: 0.3), value: model.session)
        .tint(Theme.accent)
        .sheet(item: Binding(get: { signedIn ? model.certificate : nil }, set: { _ in })) { certificate in
            CertificateView(
                info: certificate,
                trust: { model.trustCertificate(certificate.sha256) },
                decline: { model.dismissCertificate(certificate.sha256) },
                forget: model.forgetServer)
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
