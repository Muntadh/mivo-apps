#if targetEnvironment(macCatalyst)
import XCTest

/// The app in a window on a Mac: typed and clicked, made narrow and wide in the middle of a sale, and printed from.
final class MacTests: XCTestCase {
    private let app = XCUIApplication()
    private var shots: String { ProcessInfo.processInfo.environment["SHOTS"] ?? NSTemporaryDirectory() }

    override func setUp() { continueAfterFailure = true }

    private func ctl(_ what: String) {
        let done = expectation(description: what)
        URLSession.shared.dataTask(with: URL(string: "https://mivoo.cloud/__ctl/\(what)")!) { _, _, e in XCTAssertNil(e); done.fulfill() }.resume()
        wait(for: [done], timeout: 20)
    }
    private func open(_ go: String? = nil) {
        app.terminate()
        app.launchArguments = ["-AppleLanguages", "(ar)", "-AppleLocale", "ar_IQ", "-ApplePersistenceIgnoreState", "YES"] + (go.map { ["-go", $0] } ?? [])
        app.launch()
        app.activate()
    }
    private func shot(_ name: String) {
        Thread.sleep(forTimeInterval: 1.2)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: shots + "/" + name + ".png"))
        print("SHOT", name)
    }
    private func find(_ s: String) -> XCUIElement {
        app.webViews.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@ OR title CONTAINS %@ OR value CONTAINS %@", s, s, s)).firstMatch
    }
    private func tree(_ name: String) { try? app.debugDescription.write(toFile: shots + "/" + name + ".txt", atomically: true, encoding: .utf8) }
    /// pulls the window's corner
    private func size(_ dx: CGFloat, _ dy: CGFloat) {
        let w = app.windows.firstMatch
        let corner = w.coordinate(withNormalizedOffset: CGVector(dx: 1, dy: 1)).withOffset(CGVector(dx: -2, dy: -2))
        corner.press(forDuration: 0.3, thenDragTo: corner.withOffset(CGVector(dx: dx, dy: dy)))
        Thread.sleep(forTimeInterval: 2)
        print("SIZE", w.frame)
    }

    func test1_SignInWithTheKeyboard() {
        ctl("up"); ctl("out"); ctl("ar"); ctl("light")
        open()
        let user = app.webViews.textFields.firstMatch
        XCTAssertTrue(user.waitForExistence(timeout: 60))
        shot("mac-signin")
        user.tap()
        user.typeText("mivo.demo\tmade-up-1\n")
        XCTAssertTrue(find("النخبة").waitForExistence(timeout: 40), "the shop opens")
        Thread.sleep(forTimeInterval: 3)
        shot("mac-home"); tree("mac-tree")
    }

    func test2_SaleInAChangingWindow() {
        ctl("up"); ctl("in"); ctl("ar"); ctl("light")
        open("cash")
        Thread.sleep(forTimeInterval: 8)
        for item in ["خلاط", "محمصة خبز", "ميزان مطبخ"] {
            let tile = app.webViews.buttons.matching(NSPredicate(format: "label BEGINSWITH %@ OR title BEGINSWITH %@", item, item)).firstMatch
            if tile.waitForExistence(timeout: 8) { tile.tap(); Thread.sleep(forTimeInterval: 0.6) } else { print("SHOT no tile", item) }
        }
        shot("mac-sale-1")
        size(-500, -150); shot("mac-sale-2-narrow")
        XCTAssertTrue(find("67,500").exists, "the bill stays when the window is made narrow")
        size(700, 200); shot("mac-sale-3-wide")
        XCTAssertTrue(find("67,500").exists, "and when it is made wide")
    }

    func test3_PrintAndNoCamera() {
        ctl("up"); ctl("in"); ctl("ar"); ctl("light")
        open("sale")
        let row = find("#172")
        XCTAssertTrue(row.waitForExistence(timeout: 40))
        row.tap()
        let a4 = find("طباعة A4")
        XCTAssertTrue(a4.waitForExistence(timeout: 10))
        a4.tap()
        Thread.sleep(forTimeInterval: 5)
        shot("mac-print-ask"); tree("mac-print-tree")
        let send = app.buttons["إرسال أو حفظ PDF"].firstMatch
        if send.exists { send.tap(); Thread.sleep(forTimeInterval: 6); shot("mac-pdf") }
        open("cash")
        Thread.sleep(forTimeInterval: 8)
        let scan = app.webViews.buttons.matching(NSPredicate(format: "label CONTAINS %@", "امسح الباركود بالكاميرا")).firstMatch
        if scan.waitForExistence(timeout: 20) { scan.tap(); Thread.sleep(forTimeInterval: 4) }
        shot("mac-scan")
    }
}
#endif
