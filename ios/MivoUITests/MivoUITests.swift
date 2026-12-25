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

    override func record(_ issue: XCTIssue) {
        shot("failed-" + (name.split(separator: " ").last.map { String($0.dropLast()) } ?? "test")) // what the phone showed at that moment
        super.record(issue)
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
        let file = URL(fileURLWithPath: shots + "/" + name + ".png")
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? d.write(to: file)
        print("SHOT", name, d.count)
    }
    private func text(_ s: String) -> XCUIElement {
        app.webViews.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", s)).firstMatch
    }
    /// signed in: the shop's name on an iPhone, the person's on an iPad
    private var shop: XCUIElement {
        app.webViews.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'النخبة' OR label CONTAINS 'أبو علي' OR label CONTAINS 'Nukhba' OR label CONTAINS 'Abu Ali'")).firstMatch
    }
    /// a slow test Mac can miss the first touch: touch again until the box has the keyboard
    private func type(_ text: String, in box: XCUIElement) {
        for _ in 0..<4 {
            box.tap()
            if app.keyboards.firstMatch.waitForExistence(timeout: 5) { break }
        }
        Thread.sleep(forTimeInterval: 0.8)
        box.typeText(text)
    }
    private func button(_ s: String) -> XCUIElement { app.webViews.buttons.matching(NSPredicate(format: "label CONTAINS %@", s)).firstMatch }
    /// the first open asks which side this phone is for; it is asked once
    private func business() {
        let b = button("شركة أو محل")
        guard b.waitForExistence(timeout: 30) else { return }
        b.tap()
        // on a slow Mac the page is there before the launch screen has left, and the tap lands on that: a person would press again
        if !b.waitForNonExistence(timeout: 6) { print("SHOT asked-twice 0"); b.tap() }
    }
    private func signIn() {
        ctl("up"); ctl("out")
        open()
        business()
        let user = app.webViews.textFields.firstMatch
        XCTAssertTrue(user.waitForExistence(timeout: 60), "the sign-in screen")
        type("mivo.demo", in: user)
        type("made-up-1\n", in: app.webViews.secureTextFields.firstMatch)
        XCTAssertTrue(shop.waitForExistence(timeout: 40), "the shop opens")
    }

    func test1_FirstOpenWithoutInternet() {
        ctl("up"); ctl("out"); ctl("down")
        open()
        XCTAssertTrue(app.buttons["offline.retry"].waitForExistence(timeout: 60), "a screen of the app's own, not an error page")
        shot("t-offline")
        ctl("up")
        app.buttons["offline.retry"].tap()
        business()
        XCTAssertTrue(app.webViews.textFields.firstMatch.waitForExistence(timeout: 60))
        shot("t-signin")
        let privacy = app.webViews.links["سياسة الخصوصية"].firstMatch
        XCTAssertTrue(privacy.exists)
        privacy.tap()
        XCTAssertTrue(app.buttons["sheet.done"].waitForExistence(timeout: 30), "the policy opens over the app with a way back")
        XCTAssertTrue(text("البيانات التي نحفظها").waitForExistence(timeout: 30))
        shot("t-privacy")
        app.buttons["sheet.done"].tap()
        XCTAssertTrue(app.webViews.textFields.firstMatch.waitForExistence(timeout: 10))
    }

    /// the pictures of the store, in one language: day, then night
    private func pictures(_ lang: String) {
        ctl(lang); ctl("light")
        for (screen, name) in [("dash", "1-home"), ("cash", "2-cashier"), ("items", "3-items"), ("w_fs", "accounts"), ("w_parties", "6-debts"), ("w_reports", "7-profit")] {
            open(screen)
            XCTAssertTrue(shop.waitForExistence(timeout: 40))
            Thread.sleep(forTimeInterval: 4)
            if screen == "cash" {
                // a bill with a few things on it, as at a real counter (the bill of the last language goes first)
                let clear = app.webViews.buttons[lang == "ar" ? "تفريغ" : "Clear"].firstMatch
                if clear.exists, clear.isHittable { clear.tap(); Thread.sleep(forTimeInterval: 0.6) }
                for item in lang == "ar" ? ["خلاط", "محمصة خبز", "ميزان مطبخ"] : ["Blender", "Toaster", "Kitchen scale"] {
                    let tile = app.webViews.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", item)).firstMatch
                    if tile.waitForExistence(timeout: 5) { tile.tap(); Thread.sleep(forTimeInterval: 0.6) } else { print("NO TILE", item) }
                }
            }
            if screen == "cash" { XCTAssertFalse(app.keyboards.firstMatch.exists, "the keyboard stays down while items are tapped") }
            shot(lang + "/" + name)
        }
        open("sale")
        let row = text("#172")
        XCTAssertTrue(row.waitForExistence(timeout: 40))
        row.tap()
        Thread.sleep(forTimeInterval: 1)
        shot(lang + "/5-invoice")
        ctl("dark")
        open("dash")
        XCTAssertTrue(shop.waitForExistence(timeout: 40))
        Thread.sleep(forTimeInterval: 4)
        shot(lang + "/8-night")
        ctl("light"); ctl("ar")
    }

    func test2_ScanAndPrint() {
        ctl("ar"); ctl("light")
        signIn()
        shot("t-first-screen")

        open("cash")
        let scan = app.webViews.buttons["امسح الباركود بالكاميرا"].firstMatch
        XCTAssertTrue(scan.waitForExistence(timeout: 40))
        scan.tap()
        let close = app.buttons["scanner.close"]
        XCTAssertTrue(close.waitForExistence(timeout: 15))
        shot("t-scanner")
        close.tap()

        // one invoice as an A4 file, another as an 80 mm receipt: the workflow keeps both files
        for (no, paper, name) in [("#171", "طباعة A4", "t-pdf-a4"), ("#172", "80 ملم", "t-pdf-80mm")] {
            let ask = askToPrint(no, paper)
            shot("t-print-ask")
            ask.tap()
            Thread.sleep(forTimeInterval: 6)
            shot(name)
        }
        let ask = askToPrint("#172", "طباعة A4")
        app.buttons["طباعة"].firstMatch.tap()
        XCTAssertTrue(ask.waitForNonExistence(timeout: 20))
        Thread.sleep(forTimeInterval: 12)
        shot("t-print-a4")
        try? app.debugDescription.write(toFile: shots + "/print-tree.txt", atomically: true, encoding: .utf8)
    }

    private func askToPrint(_ no: String, _ paper: String) -> XCUIElement {
        open("sale")
        let row = text(no)
        XCTAssertTrue(row.waitForExistence(timeout: 40))
        row.tap()
        let b = text(paper)
        XCTAssertTrue(b.waitForExistence(timeout: 10))
        b.tap()
        let ask = app.buttons["إرسال أو حفظ PDF"].firstMatch
        XCTAssertTrue(ask.waitForExistence(timeout: 20), "the app takes over printing")
        return ask
    }

    func test3_PicturesArabic() { ctl("up"); ctl("in"); pictures("ar") }
    func test4_PicturesEnglish() { ctl("up"); ctl("in"); pictures("en") }

    /// the workflow shows the simulator a matching face every few seconds
    func test5_FaceLock() {
        ctl("up"); ctl("in"); ctl("ar"); ctl("light")
        open("dash")
        XCTAssertTrue(shop.waitForExistence(timeout: 40))
        Thread.sleep(forTimeInterval: 2)
        let me = app.webViews.buttons.matching(NSPredicate(format: "label CONTAINS %@ OR label == %@", "أبو علي", "أ")).firstMatch
        XCTAssertTrue(me.waitForExistence(timeout: 10), "the account menu")
        me.tap()
        let lock = app.webViews.switches.matching(NSPredicate(format: "label CONTAINS %@", "قفل التطبيق")).firstMatch
        XCTAssertTrue(lock.waitForExistence(timeout: 10), "the lock is offered once the iPhone has a face or a passcode")
        shot("t-menu")
        lock.tap()
        let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.buttons.element(boundBy: 1)
        if allow.waitForExistence(timeout: 6) { allow.tap() }
        Thread.sleep(forTimeInterval: 8)
        open("cash")
        shot("t-locked")
        XCTAssertTrue(app.webViews.buttons["امسح الباركود بالكاميرا"].firstMatch.waitForExistence(timeout: 40), "the face opens it")
        Thread.sleep(forTimeInterval: 6)
        shot("t-unlocked")
    }

    /// the shop's own front opens over the app, at the window's full size on an iPad, with a way back
    func test6_ShopFront() {
        ctl("up"); ctl("in"); ctl("ar"); ctl("light")
        open("w_shoporders")
        XCTAssertTrue(shop.waitForExistence(timeout: 40))
        Thread.sleep(forTimeInterval: 4)
        shot("t-shop-admin")
        let front = app.webViews.links.matching(NSPredicate(format: "label CONTAINS %@", "افتح المتجر")).firstMatch
        guard front.waitForExistence(timeout: 8) else { try? app.debugDescription.write(toFile: shots + "/shop-tree.txt", atomically: true, encoding: .utf8); return XCTFail("the way to the shop's front") }
        front.tap()
        XCTAssertTrue(app.buttons["sheet.done"].waitForExistence(timeout: 30))
        Thread.sleep(forTimeInterval: 4)
        shot("t-shop-front")
        app.buttons["sheet.done"].tap()
    }

    /// turned in the middle of a sale: the bill is still there, both ways
    func test7_TurnedMidSale() {
        ctl("up"); ctl("in"); ctl("ar"); ctl("light")
        open("cash")
        XCTAssertTrue(shop.waitForExistence(timeout: 40))
        Thread.sleep(forTimeInterval: 4)
        for item in ["محمصة خبز", "محمصة خبز"] { // the one tile that is in view on every size, twice
            let tile = app.webViews.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", item)).firstMatch
            if tile.waitForExistence(timeout: 5) { tile.tap(); Thread.sleep(forTimeInterval: 0.6) }
        }
        shot("turn-1-up")
        XCUIDevice.shared.orientation = .landscapeLeft
        Thread.sleep(forTimeInterval: 3)
        shot("turn-2-side")
        XCTAssertTrue(text("20,000").exists, "the bill came along")
        XCUIDevice.shared.orientation = .portrait
        Thread.sleep(forTimeInterval: 3)
        shot("turn-3-back")
        XCTAssertTrue(text("20,000").exists, "and back")
    }

    /// a phone that never opened Mivo: the question, the store as the whole app, back to the company's side, and an account opened
    func test8_FirstOpen() {
        ctl("up"); ctl("out"); ctl("ar"); ctl("light"); ctl("fresh")
        open()
        let shopper = button("أتسوق من محلات العراق")
        XCTAssertTrue(shopper.waitForExistence(timeout: 60), "a business or a customer?")
        shot("first-1-ask")
        shopper.tap()
        // only the store carries this as a link: on the sign-in screen it is a button
        let back = app.webViews.links.matching(NSPredicate(format: "label CONTAINS %@", "شركة لو زبون؟")).firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 40), "the store")
        XCTAssertFalse(app.buttons["sheet.done"].exists, "the store is the app itself, not a sheet")
        shot("first-2-store")
        Thread.sleep(forTimeInterval: 3) // the shops and their pictures are in: from here one tap has to do
        go(back, to: shopper, "first-2b")
        XCTAssertTrue(shopper.waitForExistence(timeout: 20), "the store's own button brings the question back")
        shopper.tap()
        XCTAssertTrue(back.waitForExistence(timeout: 40))
        open()
        XCTAssertTrue(shopper.waitForExistence(timeout: 60), "every opening asks while nobody is signed in")
        business()
        let new = button("أنشئ حسابًا")
        XCTAssertTrue(new.waitForExistence(timeout: 20), "the sign-in screen offers an account")
        shot("first-3-signin")
        go(button("شركة لو زبون؟"), to: shopper, "first-3a")
        XCTAssertTrue(shopper.waitForExistence(timeout: 20), "and so does the sign-in screen's")
        business()
        Thread.sleep(forTimeInterval: 1)
        let trade = app.webViews.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "نوع النشاط")).firstMatch // it opens a dialog, so it is not a plain button to the reader
        go(new, to: trade, "first-3b")
        XCTAssertTrue(trade.waitForExistence(timeout: 10), "the new account's form")
        shot("first-4-signup")
        type("محل التجربة", in: app.webViews.textFields.element(boundBy: 0))
        trade.tap()
        let mine = button("هذا نشاطي")
        XCTAssertTrue(mine.waitForExistence(timeout: 20))
        shot("first-5-trade")
        mine.tap()
        XCTAssertTrue(mine.waitForNonExistence(timeout: 15))
        type("Ali", in: app.webViews.textFields.element(boundBy: 1))
        type("07701234567", in: app.webViews.textFields.element(boundBy: 2))
        type("ali.try", in: app.webViews.textFields.element(boundBy: 3))
        type("made-up-1\n", in: app.webViews.secureTextFields.firstMatch)
        XCTAssertTrue(text("أكّد رقمك").waitForExistence(timeout: 30), "the code goes to WhatsApp")
        shot("first-6-code")
        type("123456", in: app.webViews.textFields.firstMatch)
        let send = button("أكّد وافتح الحساب") // the sixth digit sends the code; a touch only if it did not
        if !text("احفظ رمز الاسترجاع").waitForExistence(timeout: 8), send.exists { send.tap() }
        XCTAssertTrue(text("احفظ رمز الاسترجاع").waitForExistence(timeout: 30))
        shot("first-7-recovery")
        text("حفظت الرمز").tap()
        button("ادخل للنظام").tap()
        XCTAssertTrue(shop.waitForExistence(timeout: 40), "the account is open")
        shot("first-8-in")
    }

    /// the phone on its side, from the first question to the accounts
    func test9_OnItsSide() {
        ctl("up"); ctl("out"); ctl("ar"); ctl("light"); ctl("fresh")
        open()
        XCUIDevice.shared.orientation = .landscapeLeft
        XCTAssertTrue(button("شركة أو محل").waitForExistence(timeout: 60))
        shot("side-1-ask")
        business()
        XCTAssertTrue(app.webViews.textFields.firstMatch.waitForExistence(timeout: 20))
        shot("side-2-signin")
        ctl("in")
        for (screen, name) in [("dash", "side-3-home"), ("cash", "side-4-cashier"), ("items", "side-5-items"), ("w_fs", "side-6-accounts")] {
            open(screen)
            XCTAssertTrue(shop.waitForExistence(timeout: 40))
            Thread.sleep(forTimeInterval: 4)
            shot(name)
        }
        ctl("out")
        XCUIDevice.shared.orientation = .portrait
    }

    /// taps once; when the next screen does not come, keeps a picture and the page's own tree, and says that a second tap was needed
    private func go(_ el: XCUIElement, to next: XCUIElement, _ name: String) {
        el.tap()
        if next.waitForExistence(timeout: 20) { return }
        shot(name + "-one-tap-was-not-enough")
        try? app.debugDescription.write(toFile: shots + "/" + name + "-tree.txt", atomically: true, encoding: .utf8)
        if el.exists { el.tap() }
    }

    private func said() -> String {
        var t = ""
        let done = expectation(description: "said")
        URLSession.shared.dataTask(with: URL(string: "https://mivoo.cloud/__ctl/said")!) { d, _, _ in t = d.flatMap { String(data: $0, encoding: .utf8) } ?? ""; done.fulfill() }.resume()
        wait(for: [done], timeout: 20)
        return t
    }

    /// alerts: asked for only when the page asks, shown while the app is open, and a tap tells the page where to go
    func testA_Alerts() {
        ctl("up"); ctl("in"); ctl("ar"); ctl("light"); ctl("push")
        open("dash")
        let home = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let allow = home.alerts.buttons.element(boundBy: 1)
        XCTAssertTrue(allow.waitForExistence(timeout: 60), "the phone asks, once the page turned alerts on")
        shot("alert-1-ask")
        allow.tap()
        Thread.sleep(forTimeInterval: 4)
        XCTAssertTrue(said().contains("push"), "the page hears the answer: " + said())
        ctl("due")
        let banner = home.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", "طلبية جديدة")).firstMatch
        XCTAssertTrue(banner.waitForExistence(timeout: 40), "shown while the app is open")
        shot("alert-2-banner")
        XCTAssertTrue(banner.waitForNonExistence(timeout: 20)) // the picture took its time, so a second one is sent for the tap
        ctl("due")
        XCTAssertTrue(banner.waitForExistence(timeout: 40))
        banner.tap()
        Thread.sleep(forTimeInterval: 4)
        XCTAssertTrue(said().contains("order"), "a tap opens its place: " + said())
        ctl("nopush")
    }
}
