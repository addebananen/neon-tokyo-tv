import CryptoKit
import Foundation

/// The TV this phone is paired with: its key, its address and its name, and the few calls to it (the
/// TV's side is PhoneRemoteServer and PhoneCard in the OS). The key is never said to an address
/// before the box there has proved that it knows it too: on another Wi-Fi the same address is
/// somebody else's device.
final class Box {
    static let shared = Box()
    static let name = "neontokyo.local:8765"
    private let kept = UserDefaults.standard

    var key: String { get { kept.string(forKey: "key") ?? "" } set { kept.set(newValue, forKey: "key") } }
    var at: String { get { kept.string(forKey: "at") ?? "" } set { kept.set(newValue, forKey: "at") } }
    var named: String { get { kept.string(forKey: "named") ?? Box.name } set { kept.set(newValue, forKey: "named") } }
    var tv: String { get { kept.string(forKey: "tv") ?? "TV" } set { kept.set(newValue, forKey: "tv") } }
    var card: Bool { get { kept.object(forKey: "card") as? Bool ?? true } set { kept.set(newValue, forKey: "card") } }
    var paired: Bool { !key.isEmpty }

    private let quick: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 4; c.allowsCellularAccess = false; c.requestCachePolicy = .reloadIgnoringLocalCacheData
        return URLSession(configuration: c)
    }()
    private let slow: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 65; c.timeoutIntervalForResource = 24 * 3600; c.allowsCellularAccess = false
        return URLSession(configuration: c)
    }()

    func page(_ open: String? = nil) -> URL? {
        URL(string: "http://\(at)/#k=\(key)&app=ios" + (open.map { "&open=\($0)" } ?? ""))
    }

    /// Where the box is now, proved; nil when it isn't on this network.
    func find() async -> String? {
        guard paired else { return nil }
        var seen = Set<String>()
        for host in [at, named] where !host.isEmpty && seen.insert(host).inserted {
            if await proved(host) { if at != host { at = host }; return host }
        }
        return nil
    }

    private func proved(_ host: String) async -> Bool {
        let word = (0..<16).map { _ in String(format: "%02x", UInt8.random(in: 0...255)) }.joined()
        guard let url = URL(string: "http://\(host)/api/hello?ask=\(word)"), let (data, _) = try? await quick.data(from: url),
              let hello = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return false }
        let due = HMAC<SHA256>.authenticationCode(for: Data("neon-card:\(word)".utf8), using: SymmetricKey(data: Data(key.utf8))).map { String(format: "%02x", $0) }.joined()
        guard hello["proof"] as? String == due else { return false }
        if let n = hello["name"] as? String, !n.isEmpty, n != tv { tv = n }
        if let n = hello["local"] as? String, !n.isEmpty, n != named { named = n }
        return true
    }

    /// A box that answers at its usual name, for a phone that isn't paired yet.
    func look() async -> String? {
        guard let url = URL(string: "http://\(Box.name)/api/hello"), let (_, r) = try? await quick.data(from: url), (r as? HTTPURLResponse)?.statusCode == 200 else { return nil }
        return Box.name
    }

    private func ask(_ path: String, _ body: [String: Any]? = nil) -> URLRequest? {
        guard let url = URL(string: "http://\(at)/api/\(path)") else { return nil }
        var r = URLRequest(url: url)
        r.setValue(key, forHTTPHeaderField: "X-Neon-Key")
        if let body { r.httpMethod = "POST"; r.setValue("application/json", forHTTPHeaderField: "Content-Type"); r.httpBody = try? JSONSerialization.data(withJSONObject: body) }
        return r
    }

    func press(_ k: String) async -> Bool {
        guard let r = ask("key", ["key": k]), let (data, _) = try? await quick.data(for: r), let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return false }
        return o["result"] as? String == "ok"
    }

    func art(_ id: String) async -> Data? {
        guard let r = ask("art?id=\(id)"), let (data, res) = try? await slow.data(for: r), (res as? HTTPURLResponse)?.statusCode == 200 else { return nil }
        return data
    }

    /// The box's thin line of what plays: each card as it comes, until it ends or is let go.
    func line(_ heard: @escaping ([String: Any]) async -> Void) async throws {
        guard let r = ask("card") else { throw URLError(.badURL) }
        let (bytes, res) = try await slow.bytes(for: r)
        guard (res as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.userAuthenticationRequired) }
        for try await l in bytes.lines where l.hasPrefix("data: ") {
            if let o = try? JSONSerialization.jsonObject(with: Data(l.dropFirst(6).utf8)) as? [String: Any] { await heard(o) }
        }
    }
}
