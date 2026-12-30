import SwiftUI
import WebKit

struct TrailerPlayerView: View {
    let trailer: TrailerVideo
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    var body: some View {
        NavigationStack {
            VStack(spacing: Theme.Spacing.large) {
                Spacer()
                YouTubePlayer(key: trailer.key) { openURL($0) }
                    .aspectRatio(16 / 9, contentMode: .fit)
                if let url = TitleText.youTube(trailer.key) {
                    Button { openURL(url) } label: {
                        Label(L10n.tr("title.watch.on.youtube"), systemImage: "arrow.up.right.square")
                    }
                    .buttonStyle(.bordered)
                }
                Spacer()
                VStack(spacing: Theme.Spacing.small) {
                    Text(L10n.tr("title.trailer.youtube.note")).foregroundStyle(Theme.textMuted)
                    link("title.trailer.youtube.terms", "https://www.youtube.com/t/terms")
                    link("title.trailer.youtube.privacy", "https://policies.google.com/privacy")
                }
                .font(.footnote)
                .multilineTextAlignment(.center)
                .padding(.horizontal, Theme.Spacing.screen)
            }
            .padding(.bottom, Theme.Spacing.large)
            .frame(maxWidth: .infinity)
            .background(Theme.background)
            .navigationTitle(L10n.tr("title.trailer"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("title.close")) { dismiss() }
                }
            }
        }
    }

    @ViewBuilder
    private func link(_ label: String, _ address: String) -> some View {
        if let url = URL(string: address) { Link(L10n.tr(label), destination: url) }
    }
}

private struct YouTubePlayer: UIViewRepresentable {
    let key: String
    let open: @MainActor (URL) -> Void

    func makeCoordinator() -> YouTubePlayerDelegate { YouTubePlayerDelegate(open: open) }

    func makeUIView(context: Context) -> WKWebView {
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .nonPersistent()
        configuration.allowsInlineMediaPlayback = true
        configuration.mediaTypesRequiringUserActionForPlayback = []
        configuration.preferences.isElementFullscreenEnabled = true
        let view = WKWebView(frame: .zero, configuration: configuration)
        view.navigationDelegate = context.coordinator
        view.uiDelegate = context.coordinator
        view.scrollView.isScrollEnabled = false
        view.isOpaque = false
        view.backgroundColor = .clear
        if let request = TitleText.youTubePlayer(key) { view.load(request) }
        return view
    }

    func updateUIView(_ view: WKWebView, context: Context) {}
}

@MainActor
private final class YouTubePlayerDelegate: NSObject, WKNavigationDelegate, WKUIDelegate {
    private let open: @MainActor (URL) -> Void

    init(open: @escaping @MainActor (URL) -> Void) {
        self.open = open
    }

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction) async -> WKNavigationActionPolicy {
        guard action.targetFrame?.isMainFrame == true, let url = action.request.url, !url.path.hasPrefix("/embed/") else { return .allow }
        open(url)
        return .cancel
    }

    func webView(
        _ webView: WKWebView,
        createWebViewWith configuration: WKWebViewConfiguration,
        for action: WKNavigationAction,
        windowFeatures: WKWindowFeatures
    ) -> WKWebView? {
        if let url = action.request.url { open(url) }
        return nil
    }
}
