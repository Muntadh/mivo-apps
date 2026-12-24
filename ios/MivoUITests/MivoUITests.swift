import XCTest

/// Tries the app the way a person does, against a made-up shop (test/server.mjs), and photographs each step into $SHOTS.
final class MivoUITests: XCTestCase {
    private let app = XCUIApplication()
    private var shots: String { ProcessInfo.processInfo.environment["SHOTS"] ?? NSTemporaryDirectory() }

    override func setUp() {
        continueAfterFailure = false
        // the iPhone asks before notifications, location…; the tests need none of it
        addUIInterruptionMonitor(withDescription: "system") { a in a.buttons.element(boundBy: 0).tap(); return true }
        XCUIDevice.shared.orientation = .portrait
    }

    private func ctl(_ what: String) {
        let done = expectation(description: what)
        URLSession.shared.dataTask(with: URL(string: "https://mivoo.cloud/__ctl/\(what)")!) { _, _, e in XCTAssertNil(e); done.fulfill() }.resume()
        wait(for: [done], timeout: 20)
    }
    private func open(_ go: String? = nil) {
        app.terminate()
        app.launchArguments = ["-AppleLanguages", "(ar)", "-AppleLocale", "ar_IQ"] + (go.map { ["-go", $0] } ?? [])
        app.launch()
    }
    private func shot(_ name: String) {
        Thread.sleep(forTimeInterval: 1.2)
        let d = XCUIScreen.main.screenshot().pngRepresentation
        try? FileManager.default.createDirectory(atPath: shots, withIntermediateDirectories: true)
        try? d.write(to: URL(fileURLWithPath: shots + "/" + name + ".png"))
        print("SHOT", name, d.count)
    }
    private func text(_ s: String) -> XCUIElement {
        app.webViews.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", s)).firstMatch
    }
    private func signIn() {
        ctl("up"); ctl("out")
        open()
        let user = app.webViews.textFields.firstMatch
        XCTAssertTrue(user.waitForExistence(timeout: 60), "the sign-in screen is the first screen")
        user.tap(); user.typeText("mivo.demo")
        let pass = app.webViews.secureTextFields.firstMatch
        pass.tap(); pass.typeText("made-up-1\n")
        XCTAssertTrue(text("النخبة").waitForExistence(timeout: 40), "the shop opens")
    }

    func test1_FirstOpenWithoutInternet() {
        ctl("up"); ctl("out"); ctl("down")
        open()
        XCTAssertTrue(app.buttons["offline.retry"].waitForExistence(timeout: 60), "a screen of the app's own, not an error page")
        shot("t-offline")
        ctl("up")
        app.buttons["offline.retry"].tap()
        XCTAssertTrue(app.webViews.textFields.firstMatch.waitForExistence(timeout: 60))
        shot("t-signin")
        let privacy = app.webViews.links["سياسة الخصوصية"].firstMatch
        XCTAssertTrue(privacy.exists)
        privacy.tap()
        XCTAssertTrue(app.buttons["sheet.done"].waitForExistence(timeout: 30), "the policy opens over the app with a way back")
        shot("t-privacy")
        app.buttons["sheet.done"].tap()
        XCTAssertTrue(app.webViews.textFields.firstMatch.waitForExistence(timeout: 10))
    }

    func test2_WorkScanPrint() {
        signIn()
        shot("1-home")

        open("cash")
        let scan = app.webViews.buttons["امسح الباركود بالكاميرا"].firstMatch
        XCTAssertTrue(scan.waitForExistence(timeout: 40))
        shot("2-cashier")
        scan.tap()
        let close = app.buttons["scanner.close"]
        XCTAssertTrue(close.waitForExistence(timeout: 15))
        shot("t-scanner")
        close.tap()

        open("items")
        XCTAssertTrue(text("آيفون 15").waitForExistence(timeout: 40))
        shot("3-items")

        for (screen, name) in [("w_parties", "6-debts"), ("w_reports", "7-profit"), ("w_vouch", "8-box")] {
            open(screen)
            XCTAssertTrue(text("النخبة").waitForExistence(timeout: 40))
            Thread.sleep(forTimeInterval: 1.5)
            shot(name)
        }

        open("sale")
        let row = text("#172")
        XCTAssertTrue(row.waitForExistence(timeout: 40))
        shot("4-invoices")
        row.tap()
        Thread.sleep(forTimeInterval: 1)
        shot("5-invoice")
        let a4 = text("طباعة A4")
        XCTAssertTrue(a4.waitForExistence(timeout: 10))
        if !a4.isHittable { app.swipeUp() }
        a4.tap()
        let pdf = app.buttons["إرسال أو حفظ PDF"].firstMatch
        XCTAssertTrue(pdf.waitForExistence(timeout: 20), "the app takes over printing")
        shot("t-print-ask")
        app.buttons["طباعة"].firstMatch.tap()
        Thread.sleep(forTimeInterval: 5)
        shot("t-print")
    }
}
