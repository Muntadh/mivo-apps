import UIKit
import WebKit

/// Prints what the page asked to print. A web view on the iPhone ignores window.print(), so the app takes the call:
/// the paper comes from the page's own @page rule (A4, an 80 mm receipt, a label), and goes to an AirPrint printer or out as a PDF.
final class PrintJob: NSObject, WKNavigationDelegate, UIPrintInteractionControllerDelegate {
    private static var current: PrintJob?

    struct Paper {
        var width: CGFloat = 210, height: CGFloat? = 297, margin: CGFloat = 14 // millimetres; no height: as long as the text
        static let point: CGFloat = 72 / 25.4

        init(css: String) {
            guard let rule = css.range(of: #"@page[^{]*\{[^}]*\}"#, options: .regularExpression).map({ String(css[$0]) }) else { return }
            if let m = rule.range(of: #"size:\s*[^;}]+"#, options: .regularExpression) {
                let size = String(rule[m])
                let mm = Self.numbers(size)
                if !size.uppercased().contains("A4"), let w = mm.first { width = w; height = mm.count > 1 ? mm[1] : nil; margin = 3 }
            }
            if let m = rule.range(of: #"margin:\s*[^;}]+"#, options: .regularExpression) {
                margin = Self.numbers(String(rule[m])).first ?? 0
            }
        }
        private static func numbers(_ s: String) -> [CGFloat] {
            s.matches(of: #/(\d+(?:\.\d+)?)mm/#).compactMap { Double($0.1).map { CGFloat($0) } }
        }
    }

    private weak var host: UIViewController?
    private let paper: Paper
    private let title: String
    private let web: WKWebView

    /// html: the page as it stood when it asked to print, without its scripts
    static func start(html: String, title: String, base: URL, host: UIViewController) {
        guard !html.isEmpty, current == nil else { return }
        current = PrintJob(html: html, title: title, base: base, host: host)
    }

    private init(html: String, title: String, base: URL, host: UIViewController) {
        self.host = host
        self.title = title.isEmpty ? "Mivo" : title
        paper = Paper(css: html)
        let c = WKWebViewConfiguration()
        c.defaultWebpagePreferences.allowsContentJavaScript = false
        let width = (paper.width - 2 * paper.margin) * 96 / 25.4
        web = WKWebView(frame: CGRect(x: 0, y: 0, width: width, height: 1200), configuration: c)
        super.init()
        web.navigationDelegate = self
        web.isUserInteractionEnabled = false
        web.accessibilityElementsHidden = true
        host.view.insertSubview(web, at: 0) // behind the page: a view outside the window does not lay itself out
        web.loadHTMLString(html, baseURL: base)
    }

    func webView(_ w: WKWebView, didFail n: WKNavigation!, withError e: Error) { finish() }
    func webView(_ w: WKWebView, didFailProvisionalNavigation n: WKNavigation!, withError e: Error) { finish() }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) { self.ask() } // the fonts and the company's logo
    }

    private func ask() {
        guard let host else { return finish() }
        let a = UIAlertController(title: title, message: nil, preferredStyle: .actionSheet)
        a.addAction(UIAlertAction(title: Words.t("print"), style: .default) { _ in self.print() })
        a.addAction(UIAlertAction(title: Words.t("pdf"), style: .default) { _ in self.share() })
        a.addAction(UIAlertAction(title: Words.t("cancel"), style: .cancel) { _ in self.finish() })
        let top = host.topMost
        a.popoverPresentationController?.sourceView = top.view
        a.popoverPresentationController?.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.maxY - 80, width: 1, height: 1)
        top.present(a, animated: true)
    }

    private var sheet: CGSize {
        let h = paper.height ?? max(60, web.scrollView.contentSize.height * 25.4 / 96 + 2 * paper.margin + 4)
        return CGSize(width: paper.width * Paper.point, height: h * Paper.point)
    }

    private func print() {
        let c = UIPrintInteractionController.shared
        let info = UIPrintInfo(dictionary: nil)
        info.jobName = title
        info.outputType = .general
        c.printInfo = info
        c.printFormatter = web.viewPrintFormatter()
        c.delegate = self
        c.present(animated: true) { _, _, _ in self.finish() }
    }

    func printInteractionController(_ c: UIPrintInteractionController, choosePaper paperList: [UIPrintPaper]) -> UIPrintPaper {
        UIPrintPaper.bestPaper(forPageSize: sheet, withPapersFrom: paperList)
    }

    private func share() {
        let size = sheet, m = paper.margin * Paper.point
        let r = Renderer(size: size, margin: m)
        r.addPrintFormatter(web.viewPrintFormatter(), startingAtPageAt: 0)
        let data = NSMutableData()
        UIGraphicsBeginPDFContextToData(data, CGRect(origin: .zero, size: size), [kCGPDFContextTitle as String: title])
        r.prepare(forDrawingPages: NSRange(location: 0, length: r.numberOfPages))
        for i in 0..<max(1, r.numberOfPages) { UIGraphicsBeginPDFPage(); r.drawPage(at: i, in: UIGraphicsGetPDFContextBounds()) }
        UIGraphicsEndPDFContext()
        let bad = CharacterSet(charactersIn: "/\\:?%*|\"<>\n")
        let name = title.components(separatedBy: bad).joined(separator: "-").prefix(80)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(name).pdf")
        do { try data.write(to: url, options: .atomic) } catch { return finish() }
        host?.share(url) { self.finish() }
    }

    private func finish() {
        web.removeFromSuperview()
        Self.current = nil
    }

    private final class Renderer: UIPrintPageRenderer {
        let size: CGSize, margin: CGFloat
        init(size: CGSize, margin: CGFloat) { self.size = size; self.margin = margin }
        override var paperRect: CGRect { CGRect(origin: .zero, size: size) }
        override var printableRect: CGRect { paperRect.insetBy(dx: margin, dy: margin) }
    }
}

extension UIViewController {
    var topMost: UIViewController { presentedViewController.map { $0.isBeingDismissed ? self : $0.topMost } ?? self }

    /// hands a file on: the share sheet, or on a Mac, whose share sheet cannot save, the window that asks where to keep it
    func share(_ url: URL, done: @escaping () -> Void = {}) {
        if ProcessInfo.processInfo.isiOSAppOnMac {
            topMost.present(UIDocumentPickerViewController(forExporting: [url], asCopy: true), animated: true)
            return done()
        }
        let s = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        s.completionWithItemsHandler = { _, _, _, _ in try? FileManager.default.removeItem(at: url); done() }
        let top = topMost
        s.popoverPresentationController?.sourceView = top.view
        s.popoverPresentationController?.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.midY, width: 1, height: 1)
        top.present(s, animated: true)
    }
}
