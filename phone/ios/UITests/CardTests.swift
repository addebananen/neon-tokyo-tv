import XCTest

/// The card on a real lock screen, in the simulator, with the stand-in box (web/test/remote-mock.py)
/// on the Mac: it comes up with the film, its buttons reach the box, and the remote button opens the
/// remote. Pictures go to /tmp/neon-shots (the simulator writes on the Mac's own disk).
final class CardTests: XCTestCase {
    private let spring = XCUIApplication(bundleIdentifier: "com.apple.springboard")
    private let box = "http://127.0.0.1:8231"

    private func shot(_ name: String) {
        let dir = URL(fileURLWithPath: "/tmp/neon-shots"); try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: dir.appendingPathComponent("iphone-\(name).png"))
    }

    private func get(_ path: String) -> String {
        let done = expectation(description: path); var out = ""
        URLSession.shared.dataTask(with: URL(string: box + path)!) { d, _, _ in out = String(data: d ?? Data(), encoding: .utf8) ?? ""; done.fulfill() }.resume()
        wait(for: [done], timeout: 8); return out
    }

    /// The Mac in the cloud takes seconds over what a phone does at once: waited for, and the time told.
    private func until(_ what: String, _ seconds: Double = 60, seen: Bool = false, _ yes: () -> Bool) {
        let t = Date()
        // (each look at the lock screen stops iOS's own hand that draws it: seldom, and not at first)
        if seen { sleep(5) }
        while !yes() { if -t.timeIntervalSinceNow > seconds { XCTFail("\(what): not in \(Int(seconds)) s"); return }; if seen { sleep(7) } else { usleep(400_000) } }
        print("TIMED \(what): \(String(format: "%.1f", -t.timeIntervalSinceNow)) s")
    }

    private func tell(_ json: String) {
        var r = URLRequest(url: URL(string: box + "/mock/card")!); r.httpMethod = "POST"; r.httpBody = Data(json.utf8)
        let done = expectation(description: "told"); URLSession.shared.dataTask(with: r) { _, _, _ in done.fulfill() }.resume(); wait(for: [done], timeout: 8)
    }

    private func lock() { XCUIDevice.shared.perform(NSSelectorFromString("pressLockButton")) }

    func testTheCard() throws {
        let app = XCUIApplication()
        app.launchArguments = ["-key", "testkey", "-at", "127.0.0.1:8231"]
        app.launch()
        for name in ["Allow", "OK", "Always Allow"] { let b = spring.buttons[name]; if b.waitForExistence(timeout: 2) { b.tap() } }
        XCTAssertTrue(app.webViews.firstMatch.waitForExistence(timeout: 20), "the remote's page never came")
        sleep(12); shot("1-remote")
        // the lock screen
        lock(); sleep(2); lock(); sleep(3)
        for name in ["Allow", "Always Allow"] { let b = spring.buttons[name]; if b.waitForExistence(timeout: 1) { b.tap(); sleep(1) } }
        shot("2-lock-film")
        let pause = spring.buttons["Pause"].firstMatch
        XCTAssertTrue(pause.waitForExistence(timeout: 10), "no card with a Pause button on the lock screen")
        pause.tap()
        until("Pause reached the box") { get("/mock/pressed").contains("\"pause\"") }
        until("the card shows it is paused", seen: true) { spring.buttons["Play"].firstMatch.exists }
        shot("3-lock-paused")
        spring.buttons["On 10 seconds"].firstMatch.tap(); spring.buttons["Louder"].firstMatch.tap()
        until("10 seconds on and louder reached the box") { let p = get("/mock/pressed"); return p.contains("fwd10") && p.contains("volup") }
        // a video comes on while the phone is locked: the card follows by itself
        tell(#"{"playing":{"title":"Midnight Pretenders","artist":"Tomoko Aran","kind":"youtube","art":"a2","on":true,"duration":265000,"position":83000,"speed":1,"seek":true,"next":true}}"#)
        until("the card followed to the video behind the lock", seen: true) { spring.staticTexts["Midnight Pretenders"].firstMatch.exists }
        sleep(4); shot("4-lock-video")
        // nothing plays
        tell(#"{"playing":null}"#); until("the card rests", seen: true) { spring.staticTexts["Nothing playing"].firstMatch.exists }; sleep(1); shot("5-lock-rest")
        tell(#"{"playing":{"title":"Night Train to Hakodate","artist":"Neon Tokyo","kind":"film","art":"a1","on":true,"duration":6540000,"position":1523000,"speed":1,"seek":true}}"#); until("the film is back", seen: true) { spring.staticTexts["Night Train to Hakodate"].firstMatch.exists }
        // the remote, from the lock screen
        spring.descendants(matching: .any)["Remote"].firstMatch.tap(); sleep(3); shot("6-remote-from-card"); sleep(8); shot("6b-remote-from-card"); XCTAssertTrue(app.webViews.firstMatch.staticTexts["Living room"].exists || app.webViews.firstMatch.buttons.count > 3, "the remote is empty when opened from the card")
        XCUIDevice.shared.press(.home); sleep(2); shot("7-island")
    }
}
