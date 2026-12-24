import AVFoundation
import UIKit

/// Reads barcodes with the camera and types them into the box the page asked from. At the cashier it stays open and
/// shows what each code added, so a basket is scanned item after item.
final class ScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    private let session = AVCaptureSession()
    private let queue = DispatchQueue(label: "mivo.scan")
    private let many: Bool
    private let found: (String) -> Void
    private var preview: AVCaptureVideoPreviewLayer?
    private let output = AVCaptureMetadataOutput()
    private var turning: AnyObject? // AVCaptureDevice.RotationCoordinator, iOS 17 and later
    private var turned: NSKeyValueObservation?
    private let dim = CAShapeLayer()
    private let frameLayer = CAShapeLayer()
    private let hint = PaddedLabel()
    private let message = UILabel()
    private let settings = UIButton(configuration: .filled())
    private let light = UIButton(configuration: .plain())
    private var last = ("", Date.distantPast)
    private let tick = UINotificationFeedbackGenerator()

    init(many: Bool, found: @escaping (String) -> Void) {
        self.many = many
        self.found = found
        super.init(nibName: nil, bundle: nil)
        modalPresentationStyle = .fullScreen
    }
    required init?(coder: NSCoder) { fatalError() }
    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        view.semanticContentAttribute = Words.rightToLeft ? .forceRightToLeft : .forceLeftToRight
        view.accessibilityIdentifier = "scanner"
        dim.fillColor = UIColor.black.withAlphaComponent(0.55).cgColor
        dim.fillRule = .evenOdd
        frameLayer.fillColor = UIColor.clear.cgColor
        frameLayer.strokeColor = UIColor.white.cgColor
        frameLayer.lineWidth = 3
        frameLayer.lineCap = .round
        view.layer.addSublayer(dim)
        view.layer.addSublayer(frameLayer)

        var close = UIButton.Configuration.filled()
        close.title = Words.t(many ? "done" : "cancel")
        close.baseBackgroundColor = .white
        close.baseForegroundColor = .black
        close.cornerStyle = .capsule
        close.buttonSize = .large
        let closeButton = UIButton(configuration: close, primaryAction: UIAction { [weak self] _ in self?.dismiss(animated: true) })
        closeButton.accessibilityIdentifier = "scanner.close"

        light.configuration?.image = UIImage(systemName: "flashlight.off.fill")
        light.configuration?.baseForegroundColor = .white
        light.configuration?.contentInsets = .init(top: 14, leading: 14, bottom: 14, trailing: 14)
        light.accessibilityLabel = Words.t("scan.light")
        light.addAction(UIAction { [weak self] _ in self?.toggleLight() }, for: .touchUpInside)
        light.isHidden = true

        hint.text = Words.t("scan.hint")
        message.textColor = .white
        message.numberOfLines = 0
        message.textAlignment = .center
        message.font = .preferredFont(forTextStyle: .body)
        settings.configuration?.title = Words.t("settings")
        settings.configuration?.cornerStyle = .capsule
        settings.addAction(UIAction { _ in
            if let u = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(u) }
        }, for: .touchUpInside)
        let info = UIStackView(arrangedSubviews: [message, settings])
        info.axis = .vertical; info.alignment = .center; info.spacing = 18
        message.isHidden = true; settings.isHidden = true

        for v in [closeButton, light, hint, info] { v.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(v) }
        let g = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            closeButton.centerXAnchor.constraint(equalTo: g.centerXAnchor),
            closeButton.bottomAnchor.constraint(equalTo: g.bottomAnchor, constant: -24),
            closeButton.widthAnchor.constraint(greaterThanOrEqualToConstant: 160),
            light.topAnchor.constraint(equalTo: g.topAnchor, constant: 8),
            light.trailingAnchor.constraint(equalTo: g.trailingAnchor, constant: -12),
            hint.centerXAnchor.constraint(equalTo: g.centerXAnchor),
            hint.bottomAnchor.constraint(equalTo: closeButton.topAnchor, constant: -24),
            hint.widthAnchor.constraint(lessThanOrEqualTo: g.widthAnchor, constant: -40),
            info.centerXAnchor.constraint(equalTo: g.centerXAnchor),
            info.centerYAnchor.constraint(equalTo: g.centerYAnchor),
            info.widthAnchor.constraint(lessThanOrEqualTo: g.widthAnchor, constant: -56),
        ])
        begin()
    }

    private func begin() {
        guard let camera = Self.camera() else {
            return stop("scan.none", settings: false)
        }
        AVCaptureDevice.requestAccess(for: .video) { ok in
            DispatchQueue.main.async { ok ? self.run(camera) : self.stop("scan.denied", settings: true) }
        }
    }

    /// the back camera; on a Mac, which has none, the one it has or a camera plugged into it
    private static func camera() -> AVCaptureDevice? {
        var kinds: [AVCaptureDevice.DeviceType] = [.builtInWideAngleCamera]
        if #available(iOS 17.0, *) { kinds += [.external, .continuityCamera] }
        let all = AVCaptureDevice.DiscoverySession(deviceTypes: kinds, mediaType: .video, position: .unspecified).devices
        return all.first { $0.position == .back } ?? all.first ?? AVCaptureDevice.default(for: .video)
    }

    private func stop(_ key: String, settings s: Bool) {
        message.text = Words.t(key); message.isHidden = false; settings.isHidden = !s; hint.isHidden = true
        dim.isHidden = true; frameLayer.isHidden = true
    }

    private func run(_ camera: AVCaptureDevice) {
        guard let input = try? AVCaptureDeviceInput(device: camera), session.canAddInput(input), session.canAddOutput(output) else {
            return stop("scan.none", settings: false)
        }
        session.addInput(input)
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: .main)
        let want: [AVMetadataObject.ObjectType] = [.ean13, .ean8, .upce, .code128, .code39, .code93, .itf14, .interleaved2of5, .qr, .dataMatrix]
        output.metadataObjectTypes = want.filter(output.availableMetadataObjectTypes.contains)
        if (try? camera.lockForConfiguration()) != nil {
            if camera.isAutoFocusRangeRestrictionSupported { camera.autoFocusRangeRestriction = .near }
            if camera.isFocusModeSupported(.continuousAutoFocus) { camera.focusMode = .continuousAutoFocus }
            camera.unlockForConfiguration()
        }
        light.isHidden = !camera.hasTorch
        let p = AVCaptureVideoPreviewLayer(session: session)
        p.videoGravity = .resizeAspectFill
        view.layer.insertSublayer(p, at: 0)
        preview = p
        if #available(iOS 17.0, *) {
            // which way is up comes from the camera and the display it is shown on, also when iPhone Duo opens or closes
            let r = AVCaptureDevice.RotationCoordinator(device: camera, previewLayer: p)
            turning = r
            turned = r.observe(\.videoRotationAngleForHorizonLevelPreview) { [weak self] _, _ in DispatchQueue.main.async { self?.view.setNeedsLayout() } }
        }
        view.setNeedsLayout()
        queue.async { self.session.startRunning(); DispatchQueue.main.async { self.view.setNeedsLayout() } }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        let b = view.bounds, w = min(b.width - 56, 420), h = min(w * 0.62, b.height * 0.4)
        let r = CGRect(x: (b.width - w) / 2, y: (b.height - h) / 2 - 40, width: w, height: h)
        CATransaction.begin(); CATransaction.setDisableActions(true)
        let hole = UIBezierPath(rect: b)
        hole.append(UIBezierPath(roundedRect: r, cornerRadius: 24))
        dim.path = hole.cgPath
        frameLayer.path = corners(r, radius: 24, arm: 30)
        preview?.frame = b
        if let c = preview?.connection {
            if #available(iOS 17.0, *) {
                if let angle = (turning as? AVCaptureDevice.RotationCoordinator)?.videoRotationAngleForHorizonLevelPreview, c.isVideoRotationAngleSupported(angle) { c.videoRotationAngle = angle }
            } else if let o = view.window?.windowScene?.interfaceOrientation, c.isVideoOrientationSupported {
                c.videoOrientation = AVCaptureVideoOrientation(rawValue: o.rawValue) ?? .portrait
            }
        }
        if let p = preview, session.isRunning { output.rectOfInterest = p.metadataOutputRectConverted(fromLayerRect: r.insetBy(dx: -12, dy: -12)) }
        CATransaction.commit()
    }

    private func corners(_ r: CGRect, radius c: CGFloat, arm: CGFloat) -> CGPath {
        let p = CGMutablePath()
        let at: [(CGFloat, CGFloat, CGFloat, CGFloat)] = [(r.minX, r.minY, 1, 1), (r.maxX, r.minY, -1, 1), (r.maxX, r.maxY, -1, -1), (r.minX, r.maxY, 1, -1)]
        for (x, y, dx, dy) in at {
            p.move(to: CGPoint(x: x, y: y + dy * (c + arm)))
            p.addLine(to: CGPoint(x: x, y: y + dy * c))
            p.addQuadCurve(to: CGPoint(x: x + dx * c, y: y), control: CGPoint(x: x, y: y))
            p.addLine(to: CGPoint(x: x + dx * (c + arm), y: y))
        }
        return p
    }

    func metadataOutput(_ o: AVCaptureMetadataOutput, didOutput objects: [AVMetadataObject], from connection: AVCaptureConnection) {
        guard var code = objects.compactMap({ ($0 as? AVMetadataMachineReadableCodeObject)?.stringValue }).first?.trimmingCharacters(in: .whitespacesAndNewlines),
              !code.isEmpty, code.count <= 80 else { return }
        // UPC-A arrives as EAN-13 with a zero in front; the shop's list may hold it either way, so it goes as printed
        if code.count == 13, code.hasPrefix("0"), (objects.first as? AVMetadataMachineReadableCodeObject)?.type == .ean13 { code.removeFirst() }
        if code == last.0 && Date().timeIntervalSince(last.1) < 1.6 { last.1 = Date(); return }
        last = (code, Date())
        if many { found(code) } else { tick.notificationOccurred(.success); queue.async { self.session.stopRunning() }; dismiss(animated: true) { self.found(code) } }
    }

    /// the page's answer: what the code added, or that no item has it
    func got(ok: Bool, text: String) {
        tick.notificationOccurred(ok ? .success : .error)
        hint.text = text
        let colour = ok ? UIColor(named: "Brand") ?? .systemBlue : .systemRed
        hint.backgroundColor = colour
        frameLayer.strokeColor = colour.cgColor
        UIAccessibility.post(notification: .announcement, argument: text)
        NSObject.cancelPreviousPerformRequests(withTarget: self, selector: #selector(calm), object: nil)
        perform(#selector(calm), with: nil, afterDelay: 0.9)
    }
    @objc private func calm() { frameLayer.strokeColor = UIColor.white.cgColor }

    private func toggleLight() {
        guard let d = (session.inputs.first as? AVCaptureDeviceInput)?.device, d.hasTorch, (try? d.lockForConfiguration()) != nil else { return }
        d.torchMode = d.torchMode == .on ? .off : .on
        light.configuration?.image = UIImage(systemName: d.torchMode == .on ? "flashlight.on.fill" : "flashlight.off.fill")
        d.unlockForConfiguration()
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        queue.async { if self.session.isRunning { self.session.stopRunning() } }
    }
}

private final class PaddedLabel: UILabel {
    override init(frame: CGRect) {
        super.init(frame: frame)
        textColor = .white
        backgroundColor = UIColor.black.withAlphaComponent(0.6)
        font = .preferredFont(forTextStyle: .headline)
        numberOfLines = 2
        textAlignment = .center
        layer.cornerRadius = 18
        clipsToBounds = true
    }
    required init?(coder: NSCoder) { fatalError() }
    override func drawText(in rect: CGRect) { super.drawText(in: rect.inset(by: UIEdgeInsets(top: 10, left: 18, bottom: 10, right: 18))) }
    override var intrinsicContentSize: CGSize { let s = super.intrinsicContentSize; return CGSize(width: s.width + 36, height: s.height + 20) }
}
