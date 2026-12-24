import UIKit
import UserNotifications

/// The phone's alerts: a new order, a debt that is due, tonight's summary. What is sent, to whom and when is decided on the site.
/// Here the phone's permission is asked (only when the person turns alerts on in the page), the page gets this device's
/// address for them, and a tapped alert opens its place. The page and the app talk as written in docs/ios-app.md there.
final class Push: NSObject, UNUserNotificationCenterDelegate {
    static let shared = Push()
    /// the page hears where things stand
    var tell: (([String: Any]) -> Void)?
    /// an alert was tapped: its kind
    var open: ((String) -> Void)? { didSet { if let k = waiting, let open { waiting = nil; open(k) } } }
    private var waiting: String?
    private var token: String?
    /// turned off in the page: the phone's permission stays, but this device has no address until it is turned on again
    private var off: Bool {
        get { UserDefaults.standard.bool(forKey: "pushOff") }
        set { UserDefaults.standard.set(newValue, forKey: "pushOff") }
    }
    private let center = UNUserNotificationCenter.current()

    func start() { center.delegate = self }

    func ask() {
        off = false
        center.requestAuthorization(options: [.alert, .sound]) { _, _ in self.report() }
    }

    func turnOff() {
        off = true
        token = nil
        UIApplication.shared.unregisterForRemoteNotifications()
        center.removeAllDeliveredNotifications()
        report()
    }

    func settings() {
        if let u = URL(string: UIApplication.openNotificationSettingsURLString) { UIApplication.shared.open(u) }
    }

    /// where things stand now; with the permission given, Apple is asked again for the address, because it can change
    func report() {
        center.getNotificationSettings { s in
            DispatchQueue.main.async {
                switch s.authorizationStatus {
                case .notDetermined: self.say("new")
                case .denied: self.say("no")
                default:
                    if self.off { self.say("new") } else if self.token != nil { self.say("on"); UIApplication.shared.registerForRemoteNotifications() } else { UIApplication.shared.registerForRemoteNotifications() }
                }
            }
        }
    }

    func got(_ d: Data) {
        let t = d.map { String(format: "%02x", $0) }.joined()
        guard !off, t != token else { return }
        token = t
        say("on")
    }

    /// no address from Apple (no internet, say): the page may ask again
    func failed() { if token == nil { say("new") } }

    private func say(_ state: String) {
        var m: [String: Any] = ["t": "push", "state": state, "env": Self.env, "phone": "ios", "name": String(Self.model.prefix(40))]
        if state == "on", let token { m["token"] = token }
        tell?(m)
    }

    #if DEBUG
    private static let env = "dev"
    #else
    private static let env = "prod"
    #endif

    /// "iPhone18,2" is all the phone says of its model; the name it is sold under is not to be had from the system
    private static var model: String {
        #if targetEnvironment(macCatalyst)
        return "Mac"
        #else
        if ProcessInfo.processInfo.isiOSAppOnMac { return "Mac" }
        return UIDevice.current.model
        #endif
    }

    // MARK: alerts while the app is open, and a tap on one

    func userNotificationCenter(_ c: UNUserNotificationCenter, willPresent n: UNNotification, withCompletionHandler done: @escaping (UNNotificationPresentationOptions) -> Void) {
        done([.banner, .list, .sound])
    }

    func userNotificationCenter(_ c: UNUserNotificationCenter, didReceive r: UNNotificationResponse, withCompletionHandler done: @escaping () -> Void) {
        let k = r.notification.request.content.userInfo["k"] as? String ?? ""
        DispatchQueue.main.async {
            if k.range(of: "^[a-z]{2,12}$", options: .regularExpression) != nil { if let open = self.open { open(k) } else { self.waiting = k } }
            done()
        }
    }
}
