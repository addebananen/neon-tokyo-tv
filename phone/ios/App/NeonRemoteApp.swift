import SwiftUI
import UIKit
import WebKit
import os

@main
struct NeonRemoteApp: App {
    @Environment(\.scenePhase) private var phase
    @StateObject private var screen = Screen()

    // (as the process starts, not as a screen comes up: iOS may start the app for a button alone)
    init() { Keeper.shared.begin() }

    var body: some Scene {
        WindowGroup {
            Root(screen: screen)
                .preferredColorScheme(.dark)
                .onOpenURL { screen.open($0) }
                .onChange(of: phase, initial: true) { _, now in if now == .active { screen.woke(); Keeper.shared.follow() } }
        }
    }
}

let night = Color(red: 0.02, green: 0.043, blue: 0.118)

@MainActor
final class Screen: ObservableObject {
    enum Shows: Equatable { case looking, asking, page(URL), away }
    @Published var shows: Shows = .looking
    @Published var howTo = false
    /// The page is drawn: until then a small light turns, never an empty screen.
    @Published var drawn = false
    @Published var change: (at: String, key: String)?
    weak var web: WKWebView?
    private let box = Box.shared
    private var begun = false

    func woke() {
        if !box.paired { if !begun { begun = true; look() }; return }
        // (up already, or the TV's card is opening it: only its address is made sure of)
        if !begun { begun = true; enter(nil) }
        else if case .page = shows { let was = box.at; Task { if await box.find() != nil, box.at != was, let u = box.page() { shows = .page(u) } } }
        else if shows == .away { enter(nil) }
    }

    /// The remote's page, once the box has proved itself (some 50 ms at home): the page's address
    /// holds the phone's key.
    func enter(_ what: String?) {
        shows = .looking
        turn += 1; let mine = turn
        Task {
            let there = await box.find()
            guard mine == turn else { return }
            if there != nil, let u = box.page(what) { shows = .page(u) } else { shows = .away }
        }
    }
    private var turn = 0

    func look() {
        shows = .looking
        Task { if let at = await box.look(), let u = URL(string: "http://\(at)/#app=ios") { shows = .page(u) } else { shows = .asking } }
    }

    func typed(_ text: String) {
        var h = text.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: "http://", with: "").split(separator: "/").first.map(String.init) ?? ""
        if !h.contains(":") { h += ":8765" }
        if Screen.host(h), let u = URL(string: "http://\(h)/#app=ios") { shows = .page(u) }
    }

    static func host(_ h: String) -> Bool { h.range(of: "^[A-Za-z0-9.-]{1,80}:[0-9]{2,5}$", options: .regularExpression) != nil }
    static func key(_ k: String) -> Bool { k.range(of: "^[A-Za-z0-9_.-]{6,80}$", options: .regularExpression) != nil && !k.hasPrefix("g.") }

    /// neonremote://open?what=remote|type from the card, neonremote://join?h=…&k=… from the TV's page in Safari.
    func open(_ url: URL) {
        let q = Dictionary((URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []).map { ($0.name, $0.value ?? "") }, uniquingKeysWith: { a, _ in a })
        if url.host() == "join", let h = q["h"], let k = q["k"], Screen.host(h), Screen.key(k) {
            // (another TV than the one it knows is asked about: any page could carry such a link)
            if !box.paired || box.key == k { join(h, k) } else { change = (h, k) }
        } else if url.host() == "open", box.paired {
            begun = true
            let what = q["what"] == "type" ? "type" : "remote"
            if case .page = shows, let web, !web.isLoading, web.url?.host() != nil { web.evaluateJavaScript("window.neonOpen&&neonOpen('\(what)')"); if what == "type" { web.becomeFirstResponder() } }
            else { enter(what) }
        }
    }

    func join(_ h: String, _ k: String) {
        begun = true
        box.at = h; box.key = k; box.named = Box.name
        if let u = box.page() { shows = .page(u) }
        Keeper.shared.follow()
    }

    /// The page paired by itself (the code from the TV): its key is in its address.
    func saw(_ url: URL?) {
        guard let url, let host = url.host(), let port = url.port, let part = url.fragment() else { return }
        guard let k = part.split(separator: "&").first(where: { $0.hasPrefix("k=") }).map({ String($0.dropFirst(2)).removingPercentEncoding ?? "" }), Screen.key(k) else { return }
        let at = "\(host):\(port)"
        if k == box.key && at == box.at { return }
        box.key = k; box.at = at
        Keeper.shared.follow()
    }
}

struct Root: View {
    @ObservedObject var screen: Screen
    @State private var address = ""

    var body: some View {
        ZStack {
            night.ignoresSafeArea()
            switch screen.shows {
            case .page(let url):
                Page(url: url, screen: screen).ignoresSafeArea().opacity(screen.drawn ? 1 : 0).animation(.easeOut(duration: 0.18), value: screen.drawn)
                if !screen.drawn { ProgressView().tint(.white.opacity(0.7)) }
            case .looking where Box.shared.paired: ProgressView().tint(.white.opacity(0.7))
            case .looking: words("Looking for your TV", "The iPhone and the TV need the same Wi-Fi. The first time, iOS asks about devices on your network: allow it.") { ProgressView().tint(.white) }
            case .asking: words("Where is the TV?", "On the TV: Settings, Phone. Scan the code there with the Camera and choose “Open in the app”, or type the address it shows.") {
                TextField("192.168.1.20", text: $address).keyboardType(.numbersAndPunctuation).textInputAutocapitalization(.never).autocorrectionDisabled().submitLabel(.go)
                    .font(.title3).multilineTextAlignment(.center).padding(14).background(.white.opacity(0.08), in: .capsule).onSubmit { screen.typed(address) }
                pill("Look again") { screen.look() }
            }
            case .away: words("Can’t reach \(Box.shared.tv)", "It may be off, or the iPhone is on another Wi-Fi.") { pill("Try again") { if Box.shared.paired { screen.enter(nil) } else { screen.look() } } }
            }
        }
        .sheet(isPresented: $screen.howTo) { HowTo() }
        .alert("Another TV?", isPresented: Binding(get: { screen.change != nil }, set: { if !$0 { screen.change = nil } }), presenting: screen.change) { c in
            Button("Change") { screen.join(c.at, c.key) }
            Button("Keep", role: .cancel) {}
        } message: { c in Text("This iPhone follows \(Box.shared.tv). Follow the TV at \(c.at) instead?") }
    }

    private func words<V: View>(_ title: String, _ text: String, @ViewBuilder below: () -> V) -> some View {
        VStack(spacing: 14) { Text(title).font(.title2.weight(.semibold)); Text(text).foregroundStyle(.white.opacity(0.7)); below().padding(.top, 10) }
            .multilineTextAlignment(.center).foregroundStyle(.white).padding(32)
    }

    private func pill(_ text: String, _ go: @escaping () -> Void) -> some View {
        Button(action: go) { Text(text).fontWeight(.semibold).foregroundStyle(.black).padding(.horizontal, 24).padding(.vertical, 12).background(.white, in: .capsule) }
    }
}

/// The card by itself as the phone comes home: iOS lets only a Shortcut do that, so it is made once.
struct HowTo: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Text("By itself at home").font(.title2.weight(.semibold))
            Text("iOS lets an app put up its card only while it is open, or from a Shortcut. Made once, this one puts it there each time the iPhone joins your Wi-Fi.").foregroundStyle(.white.opacity(0.7))
            step(1, "Open Shortcuts, tap Automation, then +")
            step(2, "Pick Wi-Fi, choose your network, and Run Immediately")
            step(3, "Search for Neon Remote, pick “Show the TV’s card”, and tap Done")
            Button { openURL(URL(string: "shortcuts://")!); dismiss() } label: { Text("Open Shortcuts").fontWeight(.semibold).foregroundStyle(.black).frame(maxWidth: .infinity).padding(.vertical, 14).background(.white, in: .capsule) }.padding(.top, 6)
        }
        .foregroundStyle(.white).padding(28).presentationDetents([.medium, .large]).presentationBackground(Color(red: 0.05, green: 0.1, blue: 0.22))
    }

    private func step(_ n: Int, _ text: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) { Text("\(n)").fontWeight(.semibold).foregroundStyle(Color(red: 0.22, green: 0.77, blue: 1)).monospacedDigit(); Text(text) }
    }
}

/// The TV's own remote page (web/remote, served by the box).
struct Page: UIViewRepresentable {
    let url: URL
    let screen: Screen

    func makeCoordinator() -> Hands { Hands(screen) }

    func makeUIView(context: Context) -> WKWebView {
        let c = WKWebViewConfiguration()
        c.allowsInlineMediaPlayback = true
        c.mediaTypesRequiringUserActionForPlayback = []
        c.userContentController.addScriptMessageHandler(context.coordinator, contentWorld: .page, name: "neon")
        c.userContentController.addUserScript(WKUserScript(source: """
        (() => { let on = \(Box.shared.card); const say = (m) => webkit.messageHandlers.neon.postMessage(m);
          window.neonApp = { paste: () => say({ do: 'paste' }), copy: (text) => say({ do: 'copy', text }), card: () => on, setCard: (v) => { on = !!v; say({ do: 'card', on }); }, auto: () => say({ do: 'auto' }) }; })();
        """, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        // (drawn as its words are there, not when the last of its pictures has come)
        c.userContentController.addUserScript(WKUserScript(source: "setTimeout(() => webkit.messageHandlers.neon.postMessage({ do: 'drawn' }), 40)", injectionTime: .atDocumentEnd, forMainFrameOnly: true))
        let w = WKWebView(frame: .zero, configuration: c)
        w.isOpaque = false
        w.backgroundColor = UIColor(red: 0.02, green: 0.043, blue: 0.118, alpha: 1)
        w.scrollView.bounces = false
        w.scrollView.contentInsetAdjustmentBehavior = .never
        w.allowsLinkPreview = false
        w.navigationDelegate = context.coordinator
        context.coordinator.watch = w.observe(\.url) { w, _ in Task { @MainActor in context.coordinator.screen.saw(w.url) } }
        screen.web = w
        return w
    }

    func updateUIView(_ w: WKWebView, context: Context) {
        guard context.coordinator.loaded != url else { return }
        context.coordinator.loaded = url
        w.load(URLRequest(url: url))
    }

    static func dismantleUIView(_ w: WKWebView, coordinator: Hands) { w.configuration.userContentController.removeAllScriptMessageHandlers() }

    @MainActor
    final class Hands: NSObject, WKNavigationDelegate, WKScriptMessageHandlerWithReply {
        let screen: Screen
        var loaded: URL?
        var watch: NSKeyValueObservation?
        init(_ s: Screen) { screen = s }

        func userContentController(_ u: WKUserContentController, didReceive m: WKScriptMessage, replyHandler reply: @escaping @MainActor @Sendable (Any?, String?) -> Void) {
            guard let b = m.body as? [String: Any], m.frameInfo.isMainFrame else { reply(nil, "no"); return }
            switch b["do"] as? String {
            // (iOS asks once whether this app may read what another copied)
            case "paste": reply(String((UIPasteboard.general.string ?? "").prefix(500)), nil)
            case "copy": UIPasteboard.general.string = (b["text"] as? String).map { String($0.prefix(2000)) }; reply(true, nil)
            case "card": Box.shared.card = b["on"] as? Bool ?? true; if Box.shared.card { Keeper.shared.follow() } else { Keeper.shared.stop() }; reply(true, nil)
            case "drawn": screen.drawn = true; reply(true, nil)
            case "auto": screen.howTo = true; reply(true, nil)
            default: reply(nil, "no")
            }
        }

        func webView(_ w: WKWebView, decidePolicyFor a: WKNavigationAction, decisionHandler: @escaping @MainActor @Sendable (WKNavigationActionPolicy) -> Void) {
            // (the room's page is the box's too, on a port of its own; everything else is Safari's)
            guard let u = a.request.url, a.targetFrame?.isMainFrame != false else { decisionHandler(.allow); return }
            if u.scheme == "about" || u.host() == loaded?.host() || u.host()?.hasSuffix(".local") == true { decisionHandler(.allow); return }
            if u.scheme == "http" || u.scheme == "https" { UIApplication.shared.open(u) }
            decisionHandler(.cancel)
        }

        func webView(_ w: WKWebView, didStartProvisionalNavigation n: WKNavigation!) { screen.drawn = false }

        func webView(_ w: WKWebView, didFailProvisionalNavigation n: WKNavigation!, withError e: Error) {
            if (e as NSError).code == NSURLErrorCancelled { return }
            loaded = nil
            screen.shows = .away
        }

        func webViewWebContentProcessDidTerminate(_ w: WKWebView) { Logger(subsystem: "com.neontokyo.remote", category: "page").notice("iOS let the page go: it is fetched again"); w.reload() }
    }
}
