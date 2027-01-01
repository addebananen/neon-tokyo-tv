import AppIntents
import Foundation

/// What the card's buttons do. Both are compiled into the widget too, which draws them; iOS runs
/// them in the app itself, so they reach the TV over the home network.
struct PressIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Press a key on the TV"
    static var isDiscoverable = false

    @Parameter(title: "Key") var key: String

    init() { key = "playpause" }
    init(_ key: String) { self.key = key }

    func perform() async throws -> some IntentResult {
        await CardHands.press?(key)
        return .result()
    }
}

/// For Shortcuts: "when I join the home Wi-Fi, show the TV's card". iOS lets a card be started from
/// the background by such an intent and by nothing else an app at home can do.
struct ShowCardIntent: LiveActivityIntent, AudioPlaybackIntent {
    static var title: LocalizedStringResource = "Show the TV’s card"
    static var description = IntentDescription("Puts what the TV plays on your lock screen. Use it in an automation for your home Wi-Fi.")

    init() {}

    func perform() async throws -> some IntentResult {
        await CardHands.show?()
        return .result()
    }
}

/// The app's own hands, put in place as it starts; empty in the widget.
enum CardHands {
    static var press: ((String) async -> Void)?
    static var show: (() async -> Void)?
}
