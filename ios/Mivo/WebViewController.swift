import Network
import UIKit
import WebKit

/// The Mivo system in the app's own window. The page is drawn by the web view; what a page cannot do on an iPhone is done
/// here: the camera reads barcodes, documents print or go out as PDF, files are shared, and there is a screen for no internet.
/// The page and the app talk through one small bridge (docs/ios-app.md in the site's repository).
final class WebViewController: UIViewController {
    static let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0"
    static let home = URL(string: "https://mivoo.cloud/?app=ios")!
    static let hosts: Set<String> = ["mivoo.cloud", "www.mivoo.cloud"]
    /// pages that are not the system itself: they open in a sheet over it, with a way back (the store is the whole app for a
    /// customer, who chose it at the first open: `shopping`)
    private static let sidePages = ["/privacy", "/terms", "/help", "/delete-account", "/statement", "/store", "/menu", "/queue"]

    private var web: WKWebView!
    private let splash = UIView()
    private let mark = LaunchMark()
    private var drawn: CFTimeInterval? // when the logo's motion began
    private var leaving = false
    private var started = false
    private let offline = OfflineView()
    private var barStyle = UIStatusBarStyle.default
    private var ready = false
    private var waitingGo: String?
    private var waitingAlert: String?
    private var popups: [WKWebView: UIViewController] = [:]
    private var files: [ObjectIdentifier: URL] = [:]
    private weak var scanner: ScannerViewController?
    private let network = NWPathMonitor()
    private var online = true

    override var preferredStatusBarStyle: UIStatusBarStyle { barStyle }

    static func ours(_ url: URL?) -> Bool {
        guard let url, url.scheme == "https", let h = url.host?.lowercased() else { return false }
        return hosts.contains(h)
    }

    // MARK: the window

    override func loadView() {
        let root = UIView()
        root.backgroundColor = UIColor(named: "LaunchBackground")
        web = Self.makeWeb(handler: self)
        web.navigationDelegate = self
        web.uiDelegate = self
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.scrollView.bounces = false
        web.isOpaque = false
        web.backgroundColor = .clear
        // At the sides the page keeps clear of the camera and of iPhone Duo's upright status bar; the strip beside it takes the
        // page's own colour. On an iPad and a Mac the clock or the window's title bar stands on such a strip too; on an iPhone
        // the page draws that part itself.
        let ownTop = UIDevice.current.userInterfaceIdiom == .phone
        web.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(web)
        let safe = root.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            web.topAnchor.constraint(equalTo: ownTop ? root.topAnchor : safe.topAnchor), web.bottomAnchor.constraint(equalTo: root.bottomAnchor),
            web.leftAnchor.constraint(equalTo: safe.leftAnchor), web.rightAnchor.constraint(equalTo: safe.rightAnchor),
        ])

        splash.backgroundColor = UIColor(named: "LaunchBackground")
        mark.translatesAutoresizingMaskIntoConstraints = false
        mark.isHidden = !UIAccessibility.isReduceMotionEnabled // it starts from nothing, or stands still for those who asked for less motion
        splash.addSubview(mark)
        NSLayoutConstraint.activate([
            mark.centerXAnchor.constraint(equalTo: splash.centerXAnchor), mark.centerYAnchor.constraint(equalTo: splash.centerYAnchor),
            mark.widthAnchor.constraint(equalToConstant: 168), mark.heightAnchor.constraint(equalTo: mark.widthAnchor, multiplier: LaunchMark.unit.height / LaunchMark.unit.width),
        ])
        fill(root, splash)

        offline.isHidden = true
        offline.retry = { [weak self] in self?.reload() }
        fill(root, offline)
        view = root
    }

    private func fill(_ root: UIView, _ v: UIView) {
        v.frame = root.bounds
        v.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        root.addSubview(v)
    }

    private static func makeWeb(handler: WKScriptMessageHandler) -> WKWebView {
        let c = WKWebViewConfiguration()
        c.applicationNameForUserAgent = "MivoApp/\(version) Mobile/15E148 Safari/604.1"
        c.allowsInlineMediaPlayback = true
        c.limitsNavigationsToAppBoundDomains = true
        c.userContentController.add(Weak(handler), name: "mivo")
        // the page's own logo waits for the app's to land on it (public/side.js)
        c.userContentController.addUserScript(WKUserScript(source: "window.__mvMark=1", injectionTime: .atDocumentStart, forMainFrameOnly: true))
        c.userContentController.addUserScript(WKUserScript(source: printScript, injectionTime: .atDocumentStart, forMainFrameOnly: false))
        let w = WKWebView(frame: .zero, configuration: c)
        #if DEBUG
        if #available(iOS 16.4, *) { w.isInspectable = true }
        #endif
        return w
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        waitingGo = waitingGo ?? UserDefaults.standard.string(forKey: "go") // the tests start at a chosen screen: -go cash
        network.pathUpdateHandler = { [weak self] p in
            DispatchQueue.main.async {
                guard let self else { return }
                let was = self.online
                self.online = p.status == .satisfied
                self.offline.set(online: self.online)
                if !was && self.online && !self.offline.isHidden { self.reload() }
            }
        }
        network.start(queue: .global(qos: .utility))
        Push.shared.tell = { [weak self] m in self?.tell(m) }
        Push.shared.open = { [weak self] k in self?.alert(k) }
    }

    /// the page starts when the phone's margins are known and takes them along: by itself it hears of them a little late, and its
    /// first screen would move
    override func viewWillLayoutSubviews() {
        super.viewWillLayoutSubviews()
        guard !started, view.window != nil else { return }
        started = true
        let i = view.safeAreaInsets
        let js = "(()=>{const s=document.documentElement.style;s.setProperty('--mv-sat','\(Int(i.top))px');s.setProperty('--mv-sab','\(Int(i.bottom))px');const no=()=>{s.removeProperty('--mv-sat');s.removeProperty('--mv-sab')};addEventListener('orientationchange',no,{once:true});setTimeout(no,8000)})()"
        web.configuration.userContentController.addUserScript(WKUserScript(source: js, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        web.load(URLRequest(url: Self.home))
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        guard drawn == nil else { return }
        drawn = CACurrentMediaTime()
        if mark.isHidden { mark.isHidden = false; mark.draw() }
    }

    /// back from the phone's settings, where alerts may have been allowed or refused
    func cameBack() { if ready { Push.shared.report() } }

    /// a tapped alert opens its place; one that opened the app waits for the page
    private func alert(_ k: String) { if ready { tell(["t": "go", "k": k, "from": "push"]) } else { waitingAlert = k } }

    /// the page says when its first screen is drawn; if it never does, the person still sees whatever is there
    private func began() { DispatchQueue.main.asyncAfter(deadline: .now() + 12) { [weak self] in self?.hideSplash() } }

    private func hideSplash() {
        guard !splash.isHidden, !leaving else { return }
        leaving = true
        shown { UIView.animate(withDuration: UIAccessibility.isReduceMotionEnabled ? 0 : 0.25, animations: { self.splash.alpha = 0 }) { _ in self.gone() } }
    }

    /// calls back once what the page has drawn is really on the glass: "ready" can come a moment before that, and letting go of
    /// the logo then would show an empty screen. The page's second frame says so; a page that draws none is not waited for.
    private func shown(_ then: @escaping () -> Void) {
        var done = false
        let once = { if !done { done = true; then() } }
        web.callAsyncJavaScript("await new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))", arguments: [:], in: nil, in: .page) { _ in once() }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.7, execute: once)
    }

    /// the page has the same logo in its first screen: ours goes to that place while the page comes in around it, so there is
    /// one logo on the way and no second of waiting. The page can be used from the first moment.
    private func land(_ m: [String: Any]) {
        guard !splash.isHidden, !leaving else { here { _ in }; return }
        guard !UIAccessibility.isReduceMotionEnabled, !mark.isHidden else { here { _ in }; hideSplash(); return }
        leaving = true
        splash.isUserInteractionEnabled = false
        let said = ["x", "y", "w", "h"].map { CGFloat((m[$0] as? NSNumber)?.doubleValue ?? 0) }
        shown {
            self.web.evaluateJavaScript("window.__mvMarkAt?__mvMarkAt():null") { r, _ in
                let q = (r as? [NSNumber])?.map { CGFloat($0.doubleValue) } ?? said
                self.fly(to: self.web.convert(CGRect(x: q[0], y: q[1], width: q[2], height: q[3]), to: self.splash), m)
            }
        }
    }

    /// the page's own logo shows itself
    private func here(_ then: @escaping (Bool) -> Void) { web.evaluateJavaScript("window.__mvMarkHere&&__mvMarkHere()") { _, e in then(e == nil) } }

    private func fly(to: CGRect, _ m: [String: Any]) {
        let from = mark.frame
        guard from.width > 0, to.width > 20, to.height > 15, splash.bounds.contains(to) else {
            here { _ in }
            UIView.animate(withDuration: 0.25, animations: { self.splash.alpha = 0 }) { _ in self.gone() }
            return
        }
        func colour(_ k: String) -> UIColor? {
            guard let c = m[k] as? [NSNumber], c.count == 3 else { return nil }
            return UIColor(red: c[0].doubleValue / 255, green: c[1].doubleValue / 255, blue: c[2].doubleValue / 255, alpha: 1)
        }
        let time = 0.42, k = to.width / from.width
        mark.recolour(ribbon: colour("p"), strands: colour("c"), in: time)
        UIView.animate(withDuration: 0.28, delay: 0.1, options: [.curveEaseOut]) { self.splash.backgroundColor = UIColor(named: "LaunchBackground")?.withAlphaComponent(0) }
        let a = UIViewPropertyAnimator(duration: time, controlPoint1: CGPoint(x: 0.45, y: 0), controlPoint2: CGPoint(x: 0.2, y: 1)) {
            self.mark.transform = CGAffineTransform(translationX: to.midX - from.midX, y: to.midY - from.midY).scaledBy(x: k, y: k)
        }
        a.addCompletion { _ in
            // a page that was there at once: the ribbon finishes drawing itself in its place, then the page shows its own and ours goes from on top of it
            DispatchQueue.main.asyncAfter(deadline: .now() + max(0, (self.drawn ?? 0) + LaunchMark.time - CACurrentMediaTime())) {
                self.here { _ in self.shown { self.gone() } }
            }
        }
        a.startAnimation()
    }

    private func gone() {
        splash.isHidden = true
        splash.alpha = 1
        splash.backgroundColor = UIColor(named: "LaunchBackground")
        splash.isUserInteractionEnabled = true
        mark.transform = .identity
        mark.reset()
        leaving = false
    }

    private func reload() {
        offline.isHidden = true
        splash.isHidden = false
        ready = false
        if Self.ours(web.url) { web.reload() } else { web.load(URLRequest(url: Self.home)) }
    }

    fileprivate func failed(_ error: Error) {
        let e = error as NSError
        if e.domain == NSURLErrorDomain && e.code == NSURLErrorCancelled { return }
        if e.domain == "WebKitErrorDomain" && e.code == 102 { return } // a download took over the page load
        offline.set(online: online && e.code != NSURLErrorNotConnectedToInternet)
        offline.isHidden = false
        splash.isHidden = true
        barStyle = .default
        setNeedsStatusBarAppearanceUpdate()
    }

    // MARK: talking to the page

    private func tell(_ m: [String: Any]) {
        guard let d = try? JSONSerialization.data(withJSONObject: m), let s = String(data: d, encoding: .utf8) else { return }
        web.evaluateJavaScript("window.__mvApp&&window.__mvApp.on(\(s))", completionHandler: nil)
    }

    /// a shortcut from the app's icon: the cashier, the items, a new invoice
    func go(_ place: String) {
        if ready, place.hasPrefix("w_") { // the tests only: any window by its name, once the first screen has settled
            DispatchQueue.main.asyncAfter(deadline: .now() + 2) { self.web.evaluateJavaScript("window.__mvGo&&__mvGo(\(String(reflecting: place)))", completionHandler: nil) }
        } else if ready { tell(["t": "go", "k": place]) } else { waitingGo = place }
    }

    private func tellLock() {
        guard let kind = AppLock.kind else { return }
        tell(["t": "lock", "on": AppLock.on, "kind": kind])
    }

    private func setBars(_ m: [String: Any]) {
        func n(_ k: String) -> CGFloat { CGFloat((m[k] as? NSNumber)?.doubleValue ?? 0) / 255 }
        view.backgroundColor = UIColor(red: n("r"), green: n("g"), blue: n("b"), alpha: 1)
        barStyle = (m["dark"] as? Bool) == true ? .lightContent : .darkContent
        if let l = m["lang"] as? String { Words.lang = l }
        setNeedsStatusBarAppearanceUpdate()
    }

    private func scan(many: Bool) {
        guard scanner == nil else { return }
        let s = ScannerViewController(many: many) { [weak self] code in self?.tell(["t": "code", "v": code]) }
        scanner = s
        topMost.present(s, animated: true)
    }

    // MARK: files the page made (Excel and the like), saved through the share sheet

    fileprivate func save(_ d: WKDownload) { d.delegate = self }

    /// window.print() does nothing in a web view, so the app takes its place in every frame. The page is taken as it stands at
    /// that moment, because Mivo tidies a receipt away right after printing.
    private static let printScript = """
    (function(){
      function snap(){
        var root=document.documentElement,c=root.cloneNode(true),q=function(r,s){return Array.prototype.slice.call(r.querySelectorAll(s))};
        var a=q(root,'canvas'),b=q(c,'canvas');
        a.forEach(function(x,i){try{var m=document.createElement('img'),r=x.getBoundingClientRect();m.src=x.toDataURL('image/png');m.className=x.className;m.setAttribute('style',(x.getAttribute('style')||'')+';width:'+r.width+'px;height:'+r.height+'px');b[i].replaceWith(m)}catch(e){}});
        a=q(root,'img');b=q(c,'img');
        a.forEach(function(x,i){if(!b[i]||!/^blob:/.test(x.src))return;try{var k=document.createElement('canvas');k.width=x.naturalWidth;k.height=x.naturalHeight;k.getContext('2d').drawImage(x,0,0);b[i].src=k.toDataURL('image/png')}catch(e){}});
        a=q(root,'input,textarea,select');b=q(c,'input,textarea,select');
        a.forEach(function(x,i){var y=b[i];if(!y)return;if(x.tagName==='TEXTAREA')y.textContent=x.value;else if(x.tagName==='SELECT'){Array.prototype.forEach.call(y.options,function(o,j){o.toggleAttribute('selected',j===x.selectedIndex)})}else if(x.type==='checkbox'||x.type==='radio')y.toggleAttribute('checked',x.checked);else if(x.type!=='password')y.setAttribute('value',x.value)});
        q(c,'script,iframe,noscript,link[rel=manifest]').forEach(function(x){x.remove()});
        return '<!doctype html>'+c.outerHTML;
      }
      window.print=function(){
        var t=document.title;try{if(!t&&window.top!==window)t=window.top.document.title}catch(e){}
        try{window.webkit.messageHandlers.mivo.postMessage({t:'print',html:snap(),title:t||''})}catch(e){}
        setTimeout(function(){try{window.dispatchEvent(new Event('afterprint'))}catch(e){}},600);
      };
    })();
    """
}

/// the web view keeps its message handler for ever; this lets the window go
private final class Weak: NSObject, WKScriptMessageHandler {
    weak var h: WKScriptMessageHandler?
    init(_ h: WKScriptMessageHandler) { self.h = h }
    func userContentController(_ c: WKUserContentController, didReceive m: WKScriptMessage) { h?.userContentController(c, didReceive: m) }
}

extension WebViewController: WKScriptMessageHandler {
    func userContentController(_ c: WKUserContentController, didReceive m: WKScriptMessage) {
        // only Mivo's own pages, and the empty frames they write themselves, may ask the phone for anything
        guard let b = m.body as? [String: Any], let t = b["t"] as? String,
              Self.hosts.contains(m.frameInfo.securityOrigin.host.lowercased()) else { return }
        if t == "print" {
            PrintJob.start(html: b["html"] as? String ?? "", title: b["title"] as? String ?? "", base: Self.home, host: self)
            return
        }
        guard m.webView === web, m.frameInfo.isMainFrame else { return }
        switch t {
        case "hello": tellLock(); Push.shared.report()
        case "ready":
            ready = true
            if let to = b["logo"] as? [String: Any] { land(to) } else { hideSplash() }
            if let g = waitingGo { waitingGo = nil; go(g) }
            if let k = waitingAlert { waitingAlert = nil; alert(k) }
        case "bars": setBars(b)
        case "push":
            switch b["do"] as? String {
            case "ask": Push.shared.ask()
            case "off": Push.shared.turnOff()
            case "settings": Push.shared.settings()
            default: break
            }
        case "scan": scan(many: b["many"] as? Bool ?? false)
        case "got": scanner?.got(ok: b["ok"] as? Bool ?? false, text: String((b["text"] as? String ?? "").prefix(120)))
        case "lock":
            // turning it on or off both need the owner of the phone
            let on = b["on"] as? Bool ?? false
            AppLock.ask { ok in if ok { AppLock.on = on }; self.tellLock() }
        default: break
        }
    }
}

// MARK: navigation

extension WebViewController: WKNavigationDelegate, WKUIDelegate {
    func webView(_ w: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        if action.shouldPerformDownload { decisionHandler(.download); return }
        guard let url = action.request.url else { decisionHandler(.cancel); return }
        let scheme = (url.scheme ?? "").lowercased()
        if ["about", "blob", "data"].contains(scheme) || action.targetFrame?.isMainFrame == false { decisionHandler(.allow); return }
        if Self.ours(url) {
            if w === web, !shopping(url), Self.sidePages.contains(where: { url.path == $0 || url.path.hasPrefix($0 + "/") || url.path == $0 + ".html" }) {
                decisionHandler(.cancel)
                openSide(url)
            } else if w !== web, popups[w] != nil, url.path == "/" {
                decisionHandler(.cancel) // the side page's own way home closes it
                popups[w]?.dismiss(animated: true)
            } else { decisionHandler(.allow) }
            return
        }
        decisionHandler(.cancel)
        leave(url)
    }

    /// the customer's side: the page opens the store with "app" in its address, and from then on the store's pages stay in the
    /// window; the company's side opens a shop's front over the system
    private func shopping(_ url: URL) -> Bool {
        func store(_ u: URL?) -> Bool { u?.path == "/store" || u?.path.hasPrefix("/store/") == true }
        return store(url) && (store(web.url) || url.query?.contains("app=") == true)
    }

    /// other sites, WhatsApp, phone numbers and email open outside the app
    private func leave(_ url: URL) {
        guard ["https", "http", "tel", "mailto", "sms", "whatsapp", "maps", "facetime"].contains((url.scheme ?? "").lowercased()) else { return }
        UIApplication.shared.open(url)
    }

    private func openSide(_ url: URL) {
        let w = WKWebView(frame: .zero, configuration: web.configuration)
        // a shop's own front is worth the whole iPad; the other side pages are for reading and stay a sheet
        show(w, whole: UIDevice.current.userInterfaceIdiom == .pad && url.path.hasPrefix("/store"))
        w.load(URLRequest(url: url))
    }

    private func show(_ w: WKWebView, whole: Bool = false) {
        w.navigationDelegate = self
        w.uiDelegate = self
        let c = UIViewController()
        c.view.backgroundColor = .systemBackground
        // the page keeps clear of the camera's column on a folded iPhone Duo, and of the notch when the phone is on its side
        w.translatesAutoresizingMaskIntoConstraints = false
        c.view.addSubview(w)
        NSLayoutConstraint.activate([
            w.leadingAnchor.constraint(equalTo: c.view.safeAreaLayoutGuide.leadingAnchor),
            w.trailingAnchor.constraint(equalTo: c.view.safeAreaLayoutGuide.trailingAnchor),
            w.topAnchor.constraint(equalTo: c.view.topAnchor),
            w.bottomAnchor.constraint(equalTo: c.view.bottomAnchor),
        ])
        c.view.semanticContentAttribute = Words.rightToLeft ? .forceRightToLeft : .forceLeftToRight
        c.navigationItem.rightBarButtonItem = UIBarButtonItem(title: Words.t("done"), primaryAction: UIAction(title: Words.t("done")) { [weak c] _ in c?.dismiss(animated: true) })
        c.navigationItem.rightBarButtonItem?.accessibilityIdentifier = "sheet.done"
        let n = UINavigationController(rootViewController: c)
        n.view.semanticContentAttribute = c.view.semanticContentAttribute
        n.navigationBar.semanticContentAttribute = c.view.semanticContentAttribute
        n.modalPresentationStyle = whole ? .fullScreen : .pageSheet
        n.presentationController?.delegate = self
        popups[w] = c
        topMost.present(n, animated: true)
    }

    func webView(_ w: WKWebView, decidePolicyFor r: WKNavigationResponse, decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
        decisionHandler(r.canShowMIMEType ? .allow : .download)
    }

    func webView(_ w: WKWebView, didStartProvisionalNavigation n: WKNavigation!) { if w === web { ready = false; began() } }
    func webView(_ w: WKWebView, didFinish n: WKNavigation!) { if w === web { offline.isHidden = true; w.allowsBackForwardNavigationGestures = w.url?.path.hasPrefix("/store/") == true } else { popups[w]?.navigationItem.title = w.title } }
    func webView(_ w: WKWebView, didFail n: WKNavigation!, withError e: Error) { if w === web { failed(e) } }
    func webView(_ w: WKWebView, didFailProvisionalNavigation n: WKNavigation!, withError e: Error) { if w === web { failed(e) } else { popups[w]?.dismiss(animated: true) } }
    func webViewWebContentProcessDidTerminate(_ w: WKWebView) { if w === web { reload() } else { popups[w]?.dismiss(animated: true) } }

    // links that ask for a new window; an empty one is a paper the page writes itself, such as a journal entry to print
    func webView(_ w: WKWebView, createWebViewWith c: WKWebViewConfiguration, for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        let url = action.request.url
        if let url, !url.absoluteString.isEmpty, url.scheme != "about", url.scheme != "blob" {
            if Self.ours(url) { openSide(url) } else { leave(url) }
            return nil
        }
        let p = WKWebView(frame: view.bounds, configuration: c)
        show(p)
        return p
    }
    func webViewDidClose(_ w: WKWebView) { popups[w]?.dismiss(animated: true); popups[w] = nil }

    // the camera and the microphone inside the page: Mivo's own pages only; the iPhone itself asks the person first
    func webView(_ w: WKWebView, requestMediaCapturePermissionFor o: WKSecurityOrigin, initiatedByFrame f: WKFrameInfo, type: WKMediaCaptureType, decisionHandler: @escaping (WKPermissionDecision) -> Void) {
        decisionHandler(Self.hosts.contains(o.host.lowercased()) ? .grant : .deny)
    }

    private func dialog(_ message: String, _ build: (UIAlertController) -> Void) {
        let a = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        build(a)
        topMost.present(a, animated: true)
    }
    func webView(_ w: WKWebView, runJavaScriptAlertPanelWithMessage m: String, initiatedByFrame f: WKFrameInfo, completionHandler done: @escaping () -> Void) {
        dialog(m) { $0.addAction(UIAlertAction(title: Words.t("ok"), style: .default) { _ in done() }) }
    }
    func webView(_ w: WKWebView, runJavaScriptConfirmPanelWithMessage m: String, initiatedByFrame f: WKFrameInfo, completionHandler done: @escaping (Bool) -> Void) {
        dialog(m) {
            $0.addAction(UIAlertAction(title: Words.t("cancel"), style: .cancel) { _ in done(false) })
            $0.addAction(UIAlertAction(title: Words.t("ok"), style: .default) { _ in done(true) })
        }
    }
    func webView(_ w: WKWebView, runJavaScriptTextInputPanelWithPrompt m: String, defaultText: String?, initiatedByFrame f: WKFrameInfo, completionHandler done: @escaping (String?) -> Void) {
        dialog(m) { a in
            a.addTextField { $0.text = defaultText }
            a.addAction(UIAlertAction(title: Words.t("cancel"), style: .cancel) { _ in done(nil) })
            a.addAction(UIAlertAction(title: Words.t("ok"), style: .default) { _ in done(a.textFields?.first?.text ?? "") })
        }
    }
}

extension WebViewController: UIAdaptivePresentationControllerDelegate {
    func presentationControllerDidDismiss(_ p: UIPresentationController) {
        let c = (p.presentedViewController as? UINavigationController)?.viewControllers.first
        popups = popups.filter { $0.value !== c }
    }
}

extension WebViewController: WKDownloadDelegate {
    func webView(_ w: WKWebView, navigationAction: WKNavigationAction, didBecome d: WKDownload) { save(d) }
    func webView(_ w: WKWebView, navigationResponse: WKNavigationResponse, didBecome d: WKDownload) { save(d) }

    func download(_ d: WKDownload, decideDestinationUsing response: URLResponse, suggestedFilename name: String, completionHandler done: @escaping (URL?) -> Void) {
        // each file gets a folder of its own, so two with one name never meet
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let url = folder.appendingPathComponent((name as NSString).lastPathComponent)
        files[ObjectIdentifier(d)] = url
        done(url)
    }
    func downloadDidFinish(_ d: WKDownload) { if let u = files.removeValue(forKey: ObjectIdentifier(d)) { share(u) } }
    func download(_ d: WKDownload, didFailWithError e: Error, resumeData: Data?) { files[ObjectIdentifier(d)] = nil }
}

/// what the app shows instead of the browser's error page
private final class OfflineView: UIView {
    var retry: (() -> Void)?
    private let titleLabel = UILabel(), bodyLabel = UILabel(), icon = UIImageView()
    private let button = UIButton(configuration: .filled())

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = UIColor(named: "LaunchBackground")
        accessibilityIdentifier = "offline"
        icon.preferredSymbolConfiguration = .init(pointSize: 44, weight: .light)
        icon.tintColor = .secondaryLabel
        titleLabel.font = .preferredFont(forTextStyle: .title2)
        bodyLabel.font = .preferredFont(forTextStyle: .body)
        bodyLabel.textColor = .secondaryLabel
        for l in [titleLabel, bodyLabel] { l.numberOfLines = 0; l.textAlignment = .center; l.adjustsFontForContentSizeCategory = true }
        button.configuration?.cornerStyle = .capsule
        button.configuration?.buttonSize = .large
        button.accessibilityIdentifier = "offline.retry"
        button.addAction(UIAction { [weak self] _ in self?.retry?() }, for: .touchUpInside)
        let s = UIStackView(arrangedSubviews: [icon, titleLabel, bodyLabel, button])
        s.axis = .vertical; s.alignment = .center; s.spacing = 12
        s.setCustomSpacing(20, after: icon); s.setCustomSpacing(28, after: bodyLabel)
        s.translatesAutoresizingMaskIntoConstraints = false
        addSubview(s)
        NSLayoutConstraint.activate([
            s.centerXAnchor.constraint(equalTo: centerXAnchor), s.centerYAnchor.constraint(equalTo: centerYAnchor),
            s.widthAnchor.constraint(lessThanOrEqualToConstant: 420), s.leadingAnchor.constraint(greaterThanOrEqualTo: leadingAnchor, constant: 28),
        ])
        set(online: false)
    }
    required init?(coder: NSCoder) { fatalError() }

    func set(online: Bool) {
        icon.image = UIImage(systemName: online ? "exclamationmark.icloud" : "wifi.slash")
        titleLabel.text = Words.t(online ? "off.server" : "off.title")
        bodyLabel.text = Words.t(online ? "off.serverBody" : "off.body")
        button.configuration?.title = Words.t("off.retry")
    }
}
