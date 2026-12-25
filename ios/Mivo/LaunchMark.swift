import UIKit

/// The logo at the start of the app: one ribbon that draws itself from the foot of the M outward, blue, then turns over and
/// goes up behind as the dark strands. The owner chose this motion (Dec 25, 2026). The phone's own launch picture is the
/// plain background, so the ribbon starts from nothing and nothing jumps.
///
/// Everything is handed to Core Animation at once: it runs outside the app's own thread, so it stays smooth while the page
/// loads, and it never makes the opening wait (WebViewController lets go of it the moment the page is ready).
final class LaunchMark: UIView {
    /// the logo's own measures: 116.5 units wide, its middle at (70, 54.2)
    static let unit = CGSize(width: 116.4, height: 88.6), origin = CGPoint(x: 11.8, y: 11.7)
    private static let stroke: CGFloat = 12.5, gap: CGFloat = 15.9
    private static let blue = UIColor(red: 0x2F / 255, green: 0x6B / 255, blue: 1, alpha: 1)
    private static let dark = UIColor { $0.userInterfaceStyle == .dark ? UIColor(red: 0xD8 / 255, green: 0xCB / 255, blue: 0xB3 / 255, alpha: 1) : UIColor(red: 0x1E / 255, green: 0x1E / 255, blue: 0x1C / 255, alpha: 1) }
    /// half of the blue ribbon, and one dark strand
    private static let half: CGFloat = 148.264, strand: CGFloat = 111.835
    static let time: CFTimeInterval = 0.86

    private static let front: UIBezierPath = {
        let p = UIBezierPath()
        p.move(to: CGPoint(x: 33.626, y: 75.770)); p.addLine(to: CGPoint(x: 33.619, y: 75.778))
        p.addQuadCurve(to: CGPoint(x: 18, y: 70), controlPoint: CGPoint(x: 18, y: 94)); p.addLine(to: CGPoint(x: 18, y: 41))
        p.addQuadCurve(to: CGPoint(x: 29.124, y: 37.403), controlPoint: CGPoint(x: 18, y: 22)); p.addLine(to: CGPoint(x: 64.731, y: 86.704))
        p.addQuadCurve(to: CGPoint(x: 75.269, y: 86.704), controlPoint: CGPoint(x: 70, y: 94)); p.addLine(to: CGPoint(x: 110.876, y: 37.403))
        p.addQuadCurve(to: CGPoint(x: 122, y: 41), controlPoint: CGPoint(x: 122, y: 22)); p.addLine(to: CGPoint(x: 122, y: 70))
        p.addQuadCurve(to: CGPoint(x: 106.381, y: 75.778), controlPoint: CGPoint(x: 122, y: 94)); p.addLine(to: CGPoint(x: 106.374, y: 75.770))
        return p
    }()
    private static let over: UIBezierPath = {
        let p = UIBezierPath()
        p.move(to: CGPoint(x: 33.626, y: 75.770)); p.addLine(to: CGPoint(x: 76.984, y: 25.185))
        p.addQuadCurve(to: CGPoint(x: 100.858, y: 26.796), controlPoint: CGPoint(x: 90, y: 10)); p.addLine(to: CGPoint(x: 109.2, y: 39.7))
        return p
    }()
    private static let under: UIBezierPath = {
        let p = over.copy() as! UIBezierPath
        p.apply(CGAffineTransform(a: -1, b: 0, c: 0, d: 1, tx: 140, ty: 0))
        return p
    }()

    private let ribbon = CAShapeLayer(), upper = CAShapeLayer(), lower = CAShapeLayer()

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
        isAccessibilityElement = false
        for (l, p, cuts) in [(lower, Self.under, [Self.front, Self.over]), (upper, Self.over, [Self.front]), (ribbon, Self.front, [])] {
            l.path = p.cgPath
            l.fillColor = nil
            l.lineWidth = Self.stroke
            l.lineJoin = .round
            l.lineCap = .butt
            if !cuts.isEmpty { l.mask = Self.mask(cuts) }
            layer.addSublayer(l)
        }
        paint()
    }
    required init?(coder: NSCoder) { fatalError("not used") }

    /// a strand passes under another: a thin space stays on each side of the one above it. The strands are drawn from the
    /// foot upward together, so this space can be there from the start.
    private static func mask(_ cuts: [UIBezierPath]) -> CALayer {
        let box = CGRect(x: 0, y: -4, width: 140, height: 112), f = UIGraphicsImageRendererFormat()
        f.scale = max(UIScreen.main.scale, 2) * 1.5
        let i = UIGraphicsImageRenderer(size: box.size, format: f).image { c in
            UIColor.black.setFill()
            c.fill(CGRect(origin: .zero, size: box.size))
            c.cgContext.translateBy(x: -box.minX, y: -box.minY)
            c.cgContext.setBlendMode(.clear)
            c.cgContext.setLineWidth(gap)
            c.cgContext.setLineJoin(.round)
            for p in cuts { c.cgContext.addPath(p.cgPath); c.cgContext.strokePath() }
        }
        let m = CALayer()
        m.frame = box
        m.contents = i.cgImage
        m.contentsGravity = .resize
        return m
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let s = bounds.width / Self.unit.width, t = CATransform3DTranslate(CATransform3DMakeScale(s, s, 1), -Self.origin.x, -Self.origin.y, 0)
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        for l in [lower, upper, ribbon] { l.anchorPoint = .zero; l.position = .zero; l.transform = t; l.contentsScale = traitCollection.displayScale * s }
        CATransaction.commit()
    }

    override func traitCollectionDidChange(_ old: UITraitCollection?) { super.traitCollectionDidChange(old); paint() }
    private func paint() {
        let k = Self.dark.resolvedColor(with: traitCollection).cgColor
        ribbon.strokeColor = Self.blue.cgColor
        upper.strokeColor = k
        lower.strokeColor = k
    }

    /// the two ends leave the foot of the M together and share one speed along the whole ribbon
    func draw() {
        let n = 60, ease = CAMediaTimingFunction(controlPoints: 0.5, 0.02, 0.18, 1), whole = Self.half + Self.strand
        var a: [CGFloat] = [], b: [CGFloat] = []
        for i in 0...n {
            let d = ease.value(CGFloat(i) / CGFloat(n)) * whole
            a.append(min(d / Self.half, 1) / 2)
            b.append(max(0, d - Self.half) / Self.strand)
        }
        func run(_ l: CAShapeLayer, _ key: String, _ v: [CGFloat]) {
            let k = CAKeyframeAnimation(keyPath: key)
            k.values = v
            k.calculationMode = .linear
            k.duration = Self.time
            k.fillMode = .backwards
            l.add(k, forKey: key)
        }
        run(ribbon, "strokeStart", a.map { 0.5 - $0 })
        run(ribbon, "strokeEnd", a.map { 0.5 + $0 })
        run(upper, "strokeEnd", b)
        run(lower, "strokeEnd", b)
    }

    /// on its way to the page's own logo it takes that logo's colours: the page may be light on a phone that is dark
    func recolour(ribbon b: UIColor?, strands c: UIColor?, in time: CFTimeInterval) {
        for (l, to) in [(ribbon, b), (upper, c), (lower, c)] {
            guard let to else { continue }
            let k = CABasicAnimation(keyPath: "strokeColor")
            k.fromValue = l.strokeColor
            k.duration = time
            l.strokeColor = to.cgColor
            l.add(k, forKey: "strokeColor")
        }
    }

    /// back to how it starts, for the next time it shows (after a loss of internet)
    func reset() { paint() }
}

private extension CAMediaTimingFunction {
    /// how far along a curve is at a moment, both 0 to 1
    func value(_ x: CGFloat) -> CGFloat {
        var p: [[Float]] = []
        for i in 0..<4 { var c: [Float] = [0, 0]; getControlPoint(at: i, values: &c); p.append(c) }
        func at(_ u: CGFloat, _ k: Int) -> CGFloat {
            let v = 1 - u
            return v * v * v * CGFloat(p[0][k]) + 3 * v * v * u * CGFloat(p[1][k]) + 3 * v * u * u * CGFloat(p[2][k]) + u * u * u * CGFloat(p[3][k])
        }
        var lo: CGFloat = 0, hi: CGFloat = 1
        for _ in 0..<24 { let m = (lo + hi) / 2; if at(m, 0) < x { lo = m } else { hi = m } }
        return x <= 0 ? 0 : x >= 1 ? 1 : at((lo + hi) / 2, 1)
    }
}
