import ActivityKit
import AVFoundation
import Foundation
import Network
import UIKit
import os

/// Keeps the card on the lock screen true to what the TV plays: one thin line to the box, the
/// picture, and the Live Activity. iOS lets an app start a card only while it is open or from a
/// Shortcut; after that the app stays awake behind the lock by playing silence beside whatever else
/// sounds, so the card follows the TV all evening with no server anywhere.
@MainActor
final class Keeper {
    static let shared = Keeper()
    private let log = Logger(subsystem: "com.neontokyo.remote", category: "card")
    private let box = Box.shared
    private var activity: Activity<CardAttributes>?
    private var state = CardAttributes.ContentState()
    private var line: Task<Void, Never>?
    private var picture: Task<Void, Never>?
    private var ending: Task<Void, Never>?
    private var regret: Task<Void, Never>?
    private var silence: AVAudioPlayer?
    private let path = NWPathMonitor(requiredInterfaceType: .wifi)
    private var heardAt = Date.distantPast
    /// A Shortcut put the card up as the phone came home: it stays as a slim line between films.
    private var stays: Bool { get { UserDefaults.standard.bool(forKey: "stays") } set { UserDefaults.standard.set(newValue, forKey: "stays") } }

    func begin() {
        CardHands.press = { [weak self] k in await self?.press(k) }
        CardHands.show = { [weak self] in await self?.show() }
        // (a card from before this start of the app: taken up again, the rest let go)
        let old = Activity<CardAttributes>.activities
        activity = old.last { $0.activityState == .active || $0.activityState == .stale }
        if let a = activity { state = a.content.state }
        for a in old where a.id != activity?.id { Task { await a.end(nil, dismissalPolicy: .immediate) } }
        path.pathUpdateHandler = { [weak self] p in Task { @MainActor in if p.status == .satisfied { self?.follow() } } }
        path.start(queue: .main)
    }

    /// The app is in front, or the Wi-Fi is back: the line is made sure of.
    func follow() {
        guard box.paired, box.card else { stop(); return }
        if line != nil { return }
        line = Task { [weak self] in
            var wait = 1.0, missed = 0
            while !Task.isCancelled {
                guard let self else { return }
                if await self.box.find() != nil {
                    wait = 1; missed = 0
                    do { try await self.box.line { card in await self.heard(card) } } catch { self.log.notice("the line: \(error.localizedDescription, privacy: .public)") }
                    try? await Task.sleep(for: .seconds(0.6))
                } else {
                    missed += 1
                    // (away from home, or the TV is off: the card goes after a minute, and the app may sleep)
                    if missed == 5 { await self.end(); break }
                    try? await Task.sleep(for: .seconds(wait)); wait = min(wait * 2, 30)
                }
            }
            self?.line = nil
        }
    }

    func stop() { line?.cancel(); line = nil; Task { await end() } }

    /// From the Shortcut: the card stands even while nothing plays, ready for the first film.
    func show() async {
        box.card = true; stays = true
        follow()
        // (joining the Wi-Fi takes the phone a moment; iOS gives an intent about half a minute)
        for _ in 0..<40 where heardAt.timeIntervalSinceNow < -15 { try? await Task.sleep(for: .milliseconds(400)) }
        if heardAt.timeIntervalSinceNow >= -15 { put(force: true) }
    }

    // MARK: what the TV says

    private func heard(_ card: [String: Any]) async {
        heardAt = Date()
        log.notice("heard: \((card["playing"] as? [String: Any])?["title"] as? String ?? "nothing", privacy: .public)")
        regret?.cancel()
        if let n = card["name"] as? String, !n.isEmpty { box.tv = n }
        let p = card["playing"] as? [String: Any]
        var next = CardAttributes.ContentState()
        if let p, let title = (p["title"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines), !title.isEmpty {
            next.playing = true
            next.title = String(title.prefix(120))
            next.artist = String((p["artist"] as? String ?? p["app"] as? String ?? "").prefix(80))
            next.on = p["on"] as? Bool ?? false
            next.position = (p["position"] as? Double ?? 0) / 1000
            next.duration = (p["duration"] as? Double ?? 0) / 1000
            next.seek = p["seek"] as? Bool ?? false
            next.next = p["next"] as? Bool ?? false
            let id = (p["art"] as? String ?? "").filter { $0.isHexDigit }
            // (the same picture is kept; another title's never stands behind this one)
            if !id.isEmpty { if artId == id { next.art = state.art; next.tiny = state.tiny } else { fetch(id) } } else { artId = nil }
        } else { artId = nil }
        state = next
        put(force: false)
    }

    private var artId: String?
    private func fetch(_ id: String) {
        artId = id
        picture?.cancel()
        picture = Task { [weak self] in
            guard let data = await self?.box.art(id), !Task.isCancelled else { if self?.artId == id { self?.artId = nil }; return }
            let (file, tiny) = await Task.detached { CardArt.keep(data, id: id) }.value
            guard let self, self.artId == id, self.state.playing else { return }
            self.state.art = file; self.state.tiny = tiny
            self.put(force: false)
        }
    }

    // MARK: the card

    private func put(force: Bool) {
        guard box.card else { return }
        ending?.cancel()
        let content = ActivityContent(state: state, staleDate: state.playing && state.on && state.duration > 0 ? state.end.addingTimeInterval(120) : nil, relevanceScore: state.playing ? 100 : 10)
        if let a = activity, a.activityState == .active || a.activityState == .stale {
            push(a, content)
        } else if force || (state.playing && UIApplication.shared.applicationState != .background) {
            guard ActivityAuthorizationInfo().areActivitiesEnabled else { log.notice("Live Activities are off"); return }
            do { activity = try Activity.request(attributes: CardAttributes(tv: box.tv), content: content, pushType: nil); log.notice("the card is up") }
            catch { log.error("no card: \(error.localizedDescription, privacy: .public)") }
        }
        if activity != nil { awake() }
        // (nothing plays any more: the slim line waits a while for the next, and longer where it was asked to stay)
        if !state.playing || !state.on {
            let wait = state.playing ? 3600.0 : stays ? 6 * 3600.0 : 20 * 60.0
            ending = Task { [weak self] in try? await Task.sleep(for: .seconds(wait)); if !Task.isCancelled { await self?.end() } }
        }
    }

    /// One at a time and only the newest: iOS takes its time over each, and a press never waits for it.
    private func push(_ a: Activity<CardAttributes>, _ c: ActivityContent<CardAttributes.ContentState>) {
        coming = c
        if pushing { return }
        pushing = true
        Task {
            while let c = coming { coming = nil; let t = Date(); await a.update(c); log.notice("shown in \(Int(Date().timeIntervalSince(t) * 1000)) ms: \(c.state.title, privacy: .public) \(c.state.on ? "on" : "off", privacy: .public)") }
            pushing = false
        }
    }
    private var coming: ActivityContent<CardAttributes.ContentState>?
    private var pushing = false

    private func end() async {
        ending?.cancel()
        if let a = activity { activity = nil; await a.end(nil, dismissalPolicy: .immediate) }
        silence?.stop(); silence = nil
        try? AVAudioSession.sharedInstance().setActive(false)
    }

    /// Silence, beside the phone's own music and never instead of it: what keeps the app awake behind the lock.
    private func awake() {
        if silence?.isPlaying == true { return }
        do {
            let s = AVAudioSession.sharedInstance()
            try s.setCategory(.playback, mode: .default, options: [.mixWithOthers])
            try s.setActive(true)
            if silence == nil { silence = try AVAudioPlayer(data: Keeper.nothing); silence?.numberOfLoops = -1 }
            silence?.play()
        } catch { log.notice("can't stay awake: \(error.localizedDescription, privacy: .public)") }
    }

    /// Ten seconds of nothing, as a WAV.
    private static let nothing: Data = {
        let n: UInt32 = 80_000
        var d = Data("RIFF".utf8)
        func u32(_ v: UInt32) { withUnsafeBytes(of: v.littleEndian) { d.append(contentsOf: $0) } }
        func u16(_ v: UInt16) { withUnsafeBytes(of: v.littleEndian) { d.append(contentsOf: $0) } }
        u32(36 + n); d.append(Data("WAVEfmt ".utf8)); u32(16); u16(1); u16(1); u32(8000); u32(8000); u16(1); u16(8)
        d.append(Data("data".utf8)); u32(n); d.append(Data(repeating: 128, count: Int(n)))
        return d
    }()

    // MARK: its buttons

    /// Seen on the card at once; what the TV says next is the truth, and if it says nothing it is as it was.
    func press(_ key: String) async {
        log.notice("pressed \(key, privacy: .public)")
        let before = state, now = Date()
        func moved(_ s: Double) -> Double { let p = before.position + (before.on ? now.timeIntervalSince(before.at) : 0) + s; return before.duration > 0 ? min(before.duration, max(0, p)) : max(0, p) }
        switch key {
        case "play": state.position = moved(0); state.on = true; state.at = now
        case "pause": state.position = moved(0); state.on = false; state.at = now
        case "back10": state.position = moved(-10); state.at = now
        case "fwd10": state.position = moved(10); state.at = now
        default: break
        }
        let guessed = state != before
        if guessed { put(force: false); regret?.cancel() }
        if line == nil { follow() }
        var ok = await box.press(key)
        // (the box may have another address since the app last looked)
        if !ok, await box.find() != nil { ok = await box.press(key) }
        // (the TV has said what it plays since: that stands)
        guard guessed, heardAt < now else { return }
        regret?.cancel()
        if !ok { state = before; put(force: false); return }
        // (the wait for its word begins once the press is with it: on a slow line the card went back and then there again)
        regret = Task { [weak self] in try? await Task.sleep(for: .seconds(6)); guard !Task.isCancelled, let self else { return }; self.state = before; self.put(force: false) }
    }
}
