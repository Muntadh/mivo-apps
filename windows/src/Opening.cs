using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;

namespace Mivo
{
    /// What stands over the page while it loads: the plain ground, and the logo that draws itself on it, one ribbon from the foot of the M
    /// outward that then goes up behind as the two strands (the owner's choice, Dec 25 2026; the same shape and time as the iPhone's
    /// LaunchMark.swift). It is drawn from a thread of its own, so it stays smooth while the web view starts. When the page is ready the
    /// page itself takes over from the very same place (bridge.js), because nothing of ours can be see-through over a web view.
    sealed class Opening : Control
    {
        const float W = 12.5f, Gap = 15.9f, X0 = 11.8f, Y0 = 11.7f, Wide = 116.4f, High = 88.6f, Time = .86f;
        static readonly Line Front = new Line(q => {
            q.L(33.626f, 75.770f, 33.619f, 75.778f); q.Q(33.619f, 75.778f, 18, 94, 18, 70); q.L(18, 70, 18, 41); q.Q(18, 41, 18, 22, 29.124f, 37.403f); q.L(29.124f, 37.403f, 64.731f, 86.704f); q.Q(64.731f, 86.704f, 70, 94, 75.269f, 86.704f);
            q.L(75.269f, 86.704f, 110.876f, 37.403f); q.Q(110.876f, 37.403f, 122, 22, 122, 41); q.L(122, 41, 122, 70); q.Q(122, 70, 122, 94, 106.381f, 75.778f); q.L(106.381f, 75.778f, 106.374f, 75.770f); });
        static readonly Line Over = new Line(q => { q.L(33.626f, 75.770f, 76.984f, 25.185f); q.Q(76.984f, 25.185f, 90, 10, 100.858f, 26.796f); q.L(100.858f, 26.796f, 109.2f, 39.7f); });
        static readonly Line Under = new Line(q => { q.L(106.374f, 75.770f, 63.016f, 25.185f); q.Q(63.016f, 25.185f, 50, 10, 39.142f, 26.796f); q.L(39.142f, 26.796f, 30.8f, 39.7f); });

        public static readonly Color Blue = Color.FromArgb(0x2F, 0x6B, 0xFF);
        public readonly Color Strands; public readonly bool Still;
        readonly object gate = new object(); Bitmap picture; float shown = -1; long began; volatile bool stop; IntPtr handle; Size room;

        public Opening(bool dark)
        {
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.Opaque | ControlStyles.ResizeRedraw, true);
            Dock = DockStyle.Fill; TabStop = false; BackColor = Host.Ground(dark); Strands = dark ? Color.FromArgb(0xD8, 0xCB, 0xB3) : Color.FromArgb(0x1E, 0x1E, 0x1C);
            bool moves = true; Still = SystemParametersInfo(0x1042, 0, ref moves, 0) && !moves; // «animation effects» switched off in Windows
        }
        /// where the logo stands, in the window's own points
        public Rectangle Mark { get { lock (gate) { var k = Fit(); return new Rectangle((room.Width - k.Width) / 2, (room.Height - k.Height) / 2, k.Width, k.Height); } } }
        /// how much longer the ribbon needs, in milliseconds
        public int Rest => Still ? 0 : began == 0 ? (int)(Time * 1000) : Math.Max(0, (int)(Time * 1000) - (int)Since);
        double Since => (System.Diagnostics.Stopwatch.GetTimestamp() - began) * 1000.0 / System.Diagnostics.Stopwatch.Frequency;

        public void Begin()
        {
            if (began != 0) return; began = System.Diagnostics.Stopwatch.GetTimestamp();
            if (Still) { Invalidate(); return; }
            new Thread(() =>
            {
                while (!stop)
                {
                    float t = (float)(Since / 1000 / Time);
                    lock (gate) { if (stop || !Draw(t)) break; using (var g = Graphics.FromHwnd(handle)) Put(g); }
                    if (t >= 1) break;
                    if (DwmFlush() != 0) Thread.Sleep(15); // the next turn of the screen
                }
            }) { IsBackground = true, Name = "logo" }.Start();
        }
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); lock (gate) { handle = Handle; unit = LogicalToDeviceUnits(168); room = ClientSize; } }
        protected override void OnHandleDestroyed(EventArgs e) { stop = true; lock (gate) handle = IntPtr.Zero; base.OnHandleDestroyed(e); }
        protected override void OnSizeChanged(EventArgs e) { lock (gate) room = ClientSize; base.OnSizeChanged(e); }
        protected override void OnVisibleChanged(EventArgs e) { base.OnVisibleChanged(e); if (!Visible && began != 0) stop = true; }
        protected override void Dispose(bool all) { stop = true; if (all) lock (gate) { picture?.Dispose(); picture = null; } base.Dispose(all); }

        protected override void OnPaint(PaintEventArgs e)
        {
            lock (gate)
            {
                if (Draw(began == 0 ? 0 : Still ? 1 : (float)(Since / 1000 / Time))) e.Graphics.ExcludeClip(Put(e.Graphics));
                using (var b = new SolidBrush(BackColor)) e.Graphics.FillRectangle(b, ClientRectangle);
            }
        }
        const int Edge = 2; int unit = 168; // the logo's width on this screen, and a little ground around it
        Size Fit() => new Size(unit, (int)Math.Round(unit * High / Wide));
        Rectangle Put(Graphics g)
        {
            var r = Mark; r.Inflate(Edge, Edge); g.CompositingMode = CompositingMode.SourceCopy; g.InterpolationMode = InterpolationMode.NearestNeighbor; g.PixelOffsetMode = PixelOffsetMode.Half;
            g.DrawImage(picture, r); return r;
        }
        protected override void OnDpiChangedAfterParent(EventArgs e) { lock (gate) { unit = LogicalToDeviceUnits(168); shown = -1; picture?.Dispose(); picture = null; } base.OnDpiChangedAfterParent(e); Invalidate(); }

        /// the picture at one moment of the motion, 0 to 1; always on the plain ground, so the thin space between strands is the ground's own colour
        bool Draw(float t)
        {
            if (handle == IntPtr.Zero || room.Width < 1 || room.Height < 1) return false;
            var k = Fit(); if (picture == null) { picture = new Bitmap(k.Width + 2 * Edge, k.Height + 2 * Edge, PixelFormat.Format32bppRgb); shown = -1; }
            t = Math.Max(0, Math.Min(1, t)); if (t == shown) return true; shown = t;
            float d = Ease(t) * (Front.Long / 2 + Over.Long), a = Math.Min(d, Front.Long / 2), b = Math.Max(0, d - Front.Long / 2), s = k.Width / Wide;
            using (var g = Graphics.FromImage(picture))
            {
                g.Clear(BackColor); g.SmoothingMode = SmoothingMode.AntiAlias; g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                g.TranslateTransform(Edge, Edge); g.ScaleTransform(s, s); g.TranslateTransform(-X0, -Y0);
                void Stroke(Line l, float from, float to, Color c, float w) { var p = l.Part(from, to); if (p.Length < 2) return; using (var pen = new Pen(c, w) { LineJoin = LineJoin.Round }) g.DrawLines(pen, p); }
                if (b > 0) { Stroke(Under, 0, b, Strands, W); Stroke(Over, 0, Over.Long, BackColor, Gap); Stroke(Over, 0, b, Strands, W); Stroke(Front, 0, Front.Long, BackColor, Gap); }
                if (a > 0) Stroke(Front, Front.Long / 2 - a, Front.Long / 2 + a, Blue, W);
            }
            return true;
        }
        /// the curve (.5, .02, .18, 1)
        static float Ease(float x)
        {
            if (x <= 0) return 0; if (x >= 1) return 1; double lo = 0, hi = 1, u = .5;
            for (int i = 0; i < 24; i++) { u = (lo + hi) / 2; double v = 1 - u; if (3 * v * v * u * .5 + 3 * v * u * u * .18 + u * u * u < x) lo = u; else hi = u; }
            double w = 1 - u; return (float)(3 * w * w * u * .02 + 3 * w * u * u + u * u * u);
        }

        /// a path as many short steps, so any part of it can be drawn
        sealed class Line
        {
            readonly List<PointF> p = new List<PointF>(); readonly float[] far; public readonly float Long;
            public Line(Action<Line> make)
            {
                make(this); far = new float[p.Count];
                for (int i = 1; i < p.Count; i++) far[i] = far[i - 1] + (float)Math.Sqrt(Math.Pow(p[i].X - p[i - 1].X, 2) + Math.Pow(p[i].Y - p[i - 1].Y, 2));
                Long = far.Last();
            }
            void Add(float x, float y) { if (p.Count == 0 || p[p.Count - 1].X != x || p[p.Count - 1].Y != y) p.Add(new PointF(x, y)); }
            public void L(float x0, float y0, float x1, float y1) { Add(x0, y0); Add(x1, y1); }
            public void Q(float x0, float y0, float cx, float cy, float x1, float y1) { for (int i = 0; i <= 40; i++) { float t = i / 40f, v = 1 - t; Add(v * v * x0 + 2 * v * t * cx + t * t * x1, v * v * y0 + 2 * v * t * cy + t * t * y1); } }
            PointF On(int i, float at) { float k = (at - far[i - 1]) / (far[i] - far[i - 1]); return new PointF(p[i - 1].X + (p[i].X - p[i - 1].X) * k, p[i - 1].Y + (p[i].Y - p[i - 1].Y) * k); }
            public PointF[] Part(float from, float to)
            {
                from = Math.Max(0, from); to = Math.Min(Long, to); var o = new List<PointF>(); if (to - from < .01f) return o.ToArray();
                for (int i = 1; i < p.Count; i++)
                {
                    if (far[i] <= from) continue;
                    if (o.Count == 0) o.Add(On(i, from));
                    if (far[i] >= to) { o.Add(On(i, to)); break; }
                    o.Add(p[i]);
                }
                return o.ToArray();
            }
        }
        [DllImport("dwmapi.dll")] static extern int DwmFlush();
        [DllImport("user32.dll")] static extern bool SystemParametersInfo(int what, int n, [MarshalAs(UnmanagedType.Bool)] ref bool v, int how);
    }
}
