import UIKit

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool { Push.shared.start(); return true }
    func application(_ a: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken t: Data) { Push.shared.got(t) }
    func application(_ a: UIApplication, didFailToRegisterForRemoteNotificationsWithError e: Error) { Push.shared.failed() }
}

final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?
    private var lock: AppLock?
    private var web: WebViewController? { window?.rootViewController as? WebViewController }

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let scene = scene as? UIWindowScene else { return }
        scene.sizeRestrictions?.minimumSize = CGSize(width: 420, height: 560) // a Mac or iPad window never smaller than a phone
        let w = UIWindow(windowScene: scene)
        w.tintColor = UIColor(named: "Brand")
        w.rootViewController = WebViewController()
        w.makeKeyAndVisible()
        window = w
        lock = AppLock(scene: scene)
        lock?.coverIfNeeded(launching: true)
        if let item = options.shortcutItem { web?.go(item.type) }
    }

    func windowScene(_ windowScene: UIWindowScene, performActionFor shortcutItem: UIApplicationShortcutItem,
                     completionHandler: @escaping (Bool) -> Void) {
        web?.go(shortcutItem.type)
        completionHandler(true)
    }

    func sceneWillResignActive(_ scene: UIScene) { lock?.shield() }
    func sceneDidEnterBackground(_ scene: UIScene) { lock?.left() }
    func sceneWillEnterForeground(_ scene: UIScene) { lock?.coverIfNeeded(launching: false) }
    func sceneDidBecomeActive(_ scene: UIScene) { lock?.back(); web?.cameBack() }
}
