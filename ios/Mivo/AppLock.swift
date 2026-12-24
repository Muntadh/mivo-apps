import LocalAuthentication
import UIKit

/// The optional lock: Face ID, Touch ID or the passcode opens the app after it was closed or left for half a minute.
/// Off until the person turns it on from the account menu. While it is on, the app switcher shows the logo, not the books.
final class AppLock {
    static var on: Bool {
        get { UserDefaults.standard.bool(forKey: "lock") }
        set { UserDefaults.standard.set(newValue, forKey: "lock") }
    }
    /// "face", "touch", "code", or nil when the phone has no passcode at all
    static var kind: String? {
        let c = LAContext()
        guard c.canEvaluatePolicy(.deviceOwnerAuthentication, error: nil) else { return nil }
        _ = c.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: nil)
        switch c.biometryType { case .faceID: return "face"; case .touchID: return "touch"; default: return "code" }
    }
    static func ask(_ done: @escaping (Bool) -> Void) {
        LAContext().evaluatePolicy(.deviceOwnerAuthentication, localizedReason: Words.t("lock.why")) { ok, _ in
            DispatchQueue.main.async { done(ok) }
        }
    }

    private let window: UIWindow
    private let screen = LockScreen()
    private var leftAt: Date?
    private var locked = false
    private var asking = false

    init(scene: UIWindowScene) {
        window = UIWindow(windowScene: scene)
        window.windowLevel = .alert + 1
        window.rootViewController = screen
        window.tintColor = UIColor(named: "Brand")
        screen.unlock = { [weak self] in self?.tryOpen() }
    }

    /// on a Mac the window stays in sight beside the others, so only a closed or left one is covered there
    func shield() { if Self.on && !asking && !ProcessInfo.processInfo.isiOSAppOnMac { screen.show(locked: locked); window.isHidden = false } }
    func left() { leftAt = Date() }

    func coverIfNeeded(launching: Bool) {
        guard Self.on, Self.kind != nil else { locked = false; return }
        if launching || Date().timeIntervalSince(leftAt ?? .distantPast) > 30 { locked = true }
        if locked { screen.show(locked: true); window.isHidden = false }
    }

    func back() {
        if locked { tryOpen() } else { window.isHidden = true }
    }

    private func tryOpen() {
        guard locked, !asking else { return }
        asking = true
        Self.ask { [weak self] ok in
            guard let self else { return }
            self.locked = !ok
            if ok { self.window.isHidden = true }
            // the system's own sheet makes the app inactive for a moment: that is not leaving it
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { self.asking = false }
        }
    }
}

private final class LockScreen: UIViewController {
    var unlock: (() -> Void)?
    private let titleLabel = UILabel()
    private let button = UIButton(configuration: .filled())

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor(named: "LaunchBackground")
        let logo = UIImageView(image: UIImage(named: "Logo"))
        logo.contentMode = .scaleAspectFit
        logo.isAccessibilityElement = false
        titleLabel.font = .preferredFont(forTextStyle: .headline)
        titleLabel.adjustsFontForContentSizeCategory = true
        button.configuration?.cornerStyle = .capsule
        button.configuration?.buttonSize = .large
        button.addAction(UIAction { [weak self] _ in self?.unlock?() }, for: .touchUpInside)
        let s = UIStackView(arrangedSubviews: [titleLabel, button])
        s.axis = .vertical; s.alignment = .center; s.spacing = 16
        for v in [logo, s] { v.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(v) }
        NSLayoutConstraint.activate([
            logo.centerXAnchor.constraint(equalTo: view.centerXAnchor), logo.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            s.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            s.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -48),
        ])
    }

    func show(locked: Bool) {
        loadViewIfNeeded()
        titleLabel.text = Words.t("lock.title")
        button.configuration?.title = Words.t("lock.why")
        titleLabel.isHidden = !locked; button.isHidden = !locked
    }
}
