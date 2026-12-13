import UIKit
import WebKit

/// The Mivo site in a full-screen web view, with what a browser tab cannot do on iPhone:
/// saving exported files (Excel) and a screen of its own when there is no connection.
final class WebViewController: UIViewController, WKNavigationDelegate, WKUIDelegate {
    static let home = URL(string: "https://mivoo.cloud/?app=ios")!
    static let hosts: Set<String> = ["mivoo.cloud", "www.mivoo.cloud"]
    static let navy = UIColor.black

    private var webView: WKWebView!
    private let offline = UIView()
    private var downloadURL: URL?

    override func loadView() {
        let root = UIView()
        root.backgroundColor = Self.navy

        let config = WKWebViewConfiguration()
        config.applicationNameForUserAgent = "MivoApp/1.0 Mobile/15E148 Safari/604.1"
        config.allowsInlineMediaPlayback = true

        webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = self
        webView.uiDelegate = self
        webView.allowsBackForwardNavigationGestures = true
        webView.isOpaque = false
        webView.backgroundColor = Self.navy
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        let refresh = UIRefreshControl()
        refresh.addTarget(self, action: #selector(reloadPage), for: .valueChanged)
        webView.scrollView.refreshControl = refresh
        webView.frame = root.bounds
        webView.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        root.addSubview(webView)

        buildOffline(in: root)
        view = root
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        webView.load(URLRequest(url: Self.home))
    }

    func open(_ url: URL) {
        if isViewLoaded { webView.load(URLRequest(url: url)) }
    }

    @objc private func reloadPage() {
        offline.isHidden = true
        if webView.url == nil { webView.load(URLRequest(url: Self.home)) } else { webView.reload() }
    }

    // MARK: no connection

    private func buildOffline(in root: UIView) {
        offline.backgroundColor = Self.navy
        offline.isHidden = true
        offline.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(offline)

        let title = UILabel()
        title.text = "ما وصلنا لـ Mivo"
        title.font = .boldSystemFont(ofSize: 22)
        title.textColor = .white
        title.textAlignment = .center
        let body = UILabel()
        body.text = "تأكد من النت وحاول مرة ثانية."
        body.textColor = UIColor(white: 1, alpha: 0.8)
        body.numberOfLines = 0
        body.textAlignment = .center
        let retry = UIButton(type: .system)
        retry.setTitle("حاول مرة ثانية", for: .normal)
        retry.titleLabel?.font = .boldSystemFont(ofSize: 17)
        retry.setTitleColor(.white, for: .normal)
        retry.backgroundColor = UIColor(red: 0xE5 / 255.0, green: 0x37 / 255.0, blue: 0x0C / 255.0, alpha: 1)
        retry.layer.cornerRadius = 22
        retry.contentEdgeInsets = UIEdgeInsets(top: 12, left: 28, bottom: 12, right: 28)
        retry.addTarget(self, action: #selector(reloadPage), for: .touchUpInside)

        let stack = UIStackView(arrangedSubviews: [title, body, retry])
        stack.axis = .vertical
        stack.alignment = .center
        stack.spacing = 14
        stack.translatesAutoresizingMaskIntoConstraints = false
        offline.addSubview(stack)
        NSLayoutConstraint.activate([
            offline.leadingAnchor.constraint(equalTo: root.leadingAnchor),
            offline.trailingAnchor.constraint(equalTo: root.trailingAnchor),
            offline.topAnchor.constraint(equalTo: root.topAnchor),
            offline.bottomAnchor.constraint(equalTo: root.bottomAnchor),
            stack.centerYAnchor.constraint(equalTo: offline.centerYAnchor),
            stack.leadingAnchor.constraint(equalTo: offline.leadingAnchor, constant: 24),
            stack.trailingAnchor.constraint(equalTo: offline.trailingAnchor, constant: -24),
        ])
    }

    private func failed(_ error: Error) {
        webView.scrollView.refreshControl?.endRefreshing()
        let e = error as NSError
        if e.domain == NSURLErrorDomain && e.code == NSURLErrorCancelled { return }
        if e.domain == "WebKitErrorDomain" && e.code == 102 { return } // a download took over the page load
        offline.isHidden = false
    }

    // MARK: navigation

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        if #available(iOS 14.5, *), action.shouldPerformDownload { decisionHandler(.download); return }
        guard let url = action.request.url else { decisionHandler(.cancel); return }
        let scheme = (url.scheme ?? "").lowercased()
        if ["about", "blob", "data"].contains(scheme) { decisionHandler(.allow); return }
        if action.targetFrame?.isMainFrame == false { decisionHandler(.allow); return }
        if (scheme == "https" || scheme == "http"), let host = url.host?.lowercased(), Self.hosts.contains(host) {
            decisionHandler(.allow); return
        }
        // anything else (other sites, phone numbers, email) opens outside the app
        UIApplication.shared.open(url)
        decisionHandler(.cancel)
    }

    func webView(_ webView: WKWebView, decidePolicyFor response: WKNavigationResponse,
                 decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
        if #available(iOS 14.5, *), !response.canShowMIMEType { decisionHandler(.download); return }
        decisionHandler(.allow)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        offline.isHidden = true
        webView.scrollView.refreshControl?.endRefreshing()
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { failed(error) }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { failed(error) }
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { webView.reload() }

    // links that ask for a new window
    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if let url = action.request.url {
            if let host = url.host?.lowercased(), Self.hosts.contains(host) { webView.load(action.request) }
            else { UIApplication.shared.open(url) }
        }
        return nil
    }

    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void) {
        let a = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        a.addAction(UIAlertAction(title: "تمام", style: .default) { _ in completionHandler() })
        present(a, animated: true)
    }

    func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (Bool) -> Void) {
        let a = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        a.addAction(UIAlertAction(title: "إلغاء", style: .cancel) { _ in completionHandler(false) })
        a.addAction(UIAlertAction(title: "تمام", style: .default) { _ in completionHandler(true) })
        present(a, animated: true)
    }

}

// MARK: saving exported files (Excel and the like) through the share sheet

@available(iOS 14.5, *)
extension WebViewController: WKDownloadDelegate {
    func webView(_ webView: WKWebView, navigationAction: WKNavigationAction, didBecome download: WKDownload) {
        download.delegate = self
    }

    func webView(_ webView: WKWebView, navigationResponse: WKNavigationResponse, didBecome download: WKDownload) {
        download.delegate = self
    }

    func download(_ download: WKDownload, decideDestinationUsing response: URLResponse,
                  suggestedFilename: String, completionHandler: @escaping (URL?) -> Void) {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(suggestedFilename)
        try? FileManager.default.removeItem(at: url)
        downloadURL = url
        completionHandler(url)
    }

    func downloadDidFinish(_ download: WKDownload) {
        guard let url = downloadURL else { return }
        let share = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        share.popoverPresentationController?.sourceView = view
        share.popoverPresentationController?.sourceRect = CGRect(x: view.bounds.midX, y: view.bounds.midY, width: 1, height: 1)
        present(share, animated: true)
    }

    func download(_ download: WKDownload, didFailWithError error: Error, resumeData: Data?) {
        downloadURL = nil
    }
}
