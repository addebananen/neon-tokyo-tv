import ActivityKit
import Foundation
import UIKit

/// What the card on the lock screen shows: the app fills it in, the widget extension draws it.
struct CardAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        /// False while the TV plays nothing: the card is one slim line then.
        var playing = false
        var title = ""
        var artist = ""
        var on = false
        /// Seconds in, at `at`; the card counts on from there by itself.
        var position: Double = 0
        var duration: Double = 0
        var at = Date()
        var seek = false
        var next = false
        /// The picture's file in the group's folder (see CardArt).
        var art: String?
        /// A very small one, inside the state itself: for a signing that gives no shared folder.
        var tiny: Data?

        var start: Date { at.addingTimeInterval(-position) }
        var end: Date { start.addingTimeInterval(max(duration, 1)) }
        var share: Double { duration > 0 ? min(1, max(0, position / duration)) : 0 }
    }

    var tv: String
}

/// The picture behind the card. A Live Activity may not use the network, so the app lays the
/// picture in the folder it shares with the extension, already cut to the card's own size.
enum CardArt {
    static let size = CGSize(width: 1080, height: 440)

    static let folder: URL? = {
        for id in groups() { if let u = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: id) { return u } }
        return nil
    }()

    /// The groups this copy was signed with. Sideloadly and AltStore give them names of their own,
    /// which only the signing profile inside the app knows.
    private static func groups() -> [String] {
        var out = ["group.com.neontokyo.remote"]
        if let url = Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision"), let data = try? Data(contentsOf: url),
           let a = data.range(of: Data("<plist".utf8)), let b = data.range(of: Data("</plist>".utf8)),
           let plist = try? PropertyListSerialization.propertyList(from: data[a.lowerBound..<b.upperBound], format: nil) as? [String: Any],
           let rights = plist["Entitlements"] as? [String: Any], let signed = rights["com.apple.security.application-groups"] as? [String] { out = signed + out }
        return out
    }

    /// `small`: for the Dynamic Island. iOS draws nothing at all from a picture much larger than its place.
    static func image(_ name: String?, small: Bool = false) -> UIImage? {
        guard var name, let folder else { return nil }
        if small { name = "s-" + name }
        return UIImage(contentsOfFile: folder.appendingPathComponent(name).path)
    }

    /// Cuts `data` to the card and keeps it; the file's name, and the tiny one for a card without the folder.
    static func keep(_ data: Data, id: String) -> (file: String?, tiny: Data?) {
        guard let whole = UIImage(data: data), whole.size.width > 0, whole.size.height > 0 else { return (nil, nil) }
        func cut(_ to: CGSize) -> UIImage {
            let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
            let k = max(to.width / whole.size.width, to.height / whole.size.height)
            let w = whole.size.width * k, h = whole.size.height * k
            // (a little above the middle: faces and titles lie there)
            return UIGraphicsImageRenderer(size: to, format: f).image { _ in whole.draw(in: CGRect(x: (to.width - w) / 2, y: (to.height - h) * 0.4, width: w, height: h)) }
        }
        let tiny = cut(CGSize(width: 96, height: 39)).jpegData(compressionQuality: 0.45).flatMap { $0.count < 2200 ? $0 : nil }
        guard let folder else { return (nil, tiny) }
        let name = "card-\(id).jpg"
        // (the ones before it are let go, all but the last, which may still be fading out)
        let old = ((try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.creationDateKey])) ?? []).filter { $0.lastPathComponent.contains("card-") }
            .sorted { (((try? $0.resourceValues(forKeys: [.creationDateKey]))?.creationDate) ?? .distantPast) > (((try? $1.resourceValues(forKeys: [.creationDateKey]))?.creationDate) ?? .distantPast) }
        old.dropFirst(4).forEach { try? FileManager.default.removeItem(at: $0) }
        try? cut(CGSize(width: 204, height: 115)).jpegData(compressionQuality: 0.8)?.write(to: folder.appendingPathComponent("s-" + name), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        do { try cut(size).jpegData(compressionQuality: 0.84)?.write(to: folder.appendingPathComponent(name), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) } catch { return (nil, tiny) }
        return (name, nil)
    }
}
