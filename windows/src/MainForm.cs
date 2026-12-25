using System;
using System.Collections.Generic;
using System.Drawing;
using System.Linq;
using System.Net.NetworkInformation;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace Mivo
{
    /// The Mivo system in the app's own window. The pages are drawn by Windows' web view; what a page cannot do on a shop's computer is
    /// done here: receipts print with no question, the cash drawer opens, and there is a screen for no internet.
    sealed class MainForm : Form
    {
        // pages that are not the system itself open in a window beside it
        static readonly string[] Side = { "/privacy", "/terms", "/help", "/delete-account", "/statement", "/menu", "/queue" };
        readonly WebView2 web = new WebView2 { Dock = DockStyle.Fill, Visible = false };
        readonly Opening cover = new Opening(Kept.Now.dark); string markScript;
        readonly Printing printing; readonly Timer late = new Timer { Interval = 12000 }, land = new Timer(), retry = new Timer { Interval = 15000 };
        bool full, off; Rectangle was; FormWindowState wasState;

        public MainForm()
        {
            printing = new Printing(this);
            Text = "Mivo"; Icon = Host.Icon; AutoScaleMode = AutoScaleMode.Dpi; AutoScaleDimensions = new SizeF(96, 96); MinimumSize = new Size(480, 480);
            var k = Kept.Now; var area = Screen.PrimaryScreen.WorkingArea;
            if (k.at != null && k.at.Length == 4 && Screen.AllScreens.Any(s => s.WorkingArea.IntersectsWith(new Rectangle(k.at[0] + 40, k.at[1] + 10, 200, 40)))) { StartPosition = FormStartPosition.Manual; Bounds = new Rectangle(k.at[0], k.at[1], k.at[2], k.at[3]); if (k.max) WindowState = FormWindowState.Maximized; }
            else { StartPosition = FormStartPosition.CenterScreen; ClientSize = new Size(Math.Min(1360, area.Width * 9 / 10), Math.Min(860, area.Height * 9 / 10)); WindowState = FormWindowState.Maximized; }
            BackColor = web.DefaultBackgroundColor = cover.BackColor; Controls.Add(cover); Controls.Add(web); cover.BringToFront();
            late.Tick += (o, e) => Uncover(); land.Tick += (o, e) => Land(); retry.Tick += (o, e) => { if (off) Home(); };
            NetworkChange.NetworkAvailabilityChanged += (o, e) => { if (e.IsAvailable) try { BeginInvoke((Action)(async () => { await Task.Delay(1500); if (off) Home(); })); } catch (InvalidOperationException) { } };
        }
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); var b = Kept.Now.bar; Host.Bar(this, b != null && b.Length == 3 ? Color.FromArgb(b[0], b[1], b[2]) : BackColor, Kept.Now.dark); }

        protected override async void OnLoad(EventArgs e)
        {
            base.OnLoad(e); late.Start(); BeginInvoke((Action)(async () => { await Task.Delay(120); cover.Begin(); })); // once the window itself is on the screen
            try
            {
                await Host.Ready(web, true); var c = web.CoreWebView2;
                c.WebMessageReceived += Told; c.PermissionRequested += Host.Permissions; c.NavigationStarting += Going; c.NavigationCompleted += Came;
                c.NewWindowRequested += (o, a) => { a.Handled = true; if (Host.Ours(a.Uri)) Beside(a.Uri); else Out.Open(a.Uri); };
                c.ContainsFullScreenElementChanged += (o, a) => Full(c.ContainsFullScreenElement);
                c.ProcessFailed += (o, a) => { if (a.ProcessFailedKind == CoreWebView2ProcessFailedKind.RenderProcessExited) BeginInvoke((Action)(() => c.Reload())); else if (a.ProcessFailedKind == CoreWebView2ProcessFailedKind.BrowserProcessExited) BeginInvoke((Action)(() => { Application.Restart(); })); };
                if (!cover.Still) markScript = await c.AddScriptToExecuteOnDocumentCreatedAsync("if(window.top===window){window.__mvMark=1;window.__mvOpen=" + Json.Write(Stand()) + "}");
                web.AcceleratorKeys(this);
                web.Visible = true; c.Navigate(Host.Home);
            }
            catch (InvalidOperationException) { } // closed while it was starting
        }

        void Home() { retry.Stop(); web.CoreWebView2?.Navigate(Host.Home); }
        void Uncover()
        {
            late.Stop(); land.Stop(); if (!cover.Visible) return; cover.Visible = false; web.Focus();
            if (markScript != null) { web.CoreWebView2?.RemoveScriptToExecuteOnDocumentCreated(markScript); markScript = null; } // only the opening has the moving logo
            Tell(new { t = "go" });
        }
        // The page has the very same picture on itself, behind our cover. When it is ready it is told where our logo stands now; it says
        // «covered», our cover goes, and from there the page moves the logo to its own place, or lets it fade when it has none (bridge.js).
        Dictionary<string, object> logo; bool landing;
        void Go(Dictionary<string, object> to)
        {
            if (!cover.Visible || cover.Still) { Tell(new { t = "here" }); Uncover(); return; }
            if (landing) return; landing = true; logo = to; int wait = cover.Rest; if (wait > 0) { land.Interval = wait; land.Start(); } else Land();
        }
        void Land()
        {
            land.Stop(); if (!cover.Visible) return; Tell(Stand()); late.Stop(); late.Interval = 1200; late.Start(); // a page that does not answer is shown as it is
        }
        object Stand() { var r = cover.Mark; return new { t = "land", x = r.X, y = r.Y, w = r.Width, h = r.Height, g = Css(cover.BackColor), k = Css(cover.Strands), b = Css(Opening.Blue), logo }; }
        static string Css(Color c) => "rgb(" + c.R + "," + c.G + "," + c.B + ")";
        public void ComeForward() { if (WindowState == FormWindowState.Minimized) WindowState = Kept.Now.max ? FormWindowState.Maximized : FormWindowState.Normal; TopMost = true; Activate(); TopMost = false; web.Focus(); }
        void Beside(string url) => new SideForm(this, url).Show(this);

        void Going(object o, CoreWebView2NavigationStartingEventArgs e)
        {
            if (e.Uri.StartsWith("about:")) return;
            if (!Host.Ours(e.Uri)) { e.Cancel = true; Out.Open(e.Uri); return; }
            var u = new Uri(e.Uri); string p = u.AbsolutePath;
            bool store = p == "/store" || p == "/store.html" || p.StartsWith("/store/"), inStore = Uri.TryCreate(web.CoreWebView2.Source, UriKind.Absolute, out Uri at) && at.AbsolutePath.StartsWith("/store");
            // a customer gets the store as the whole app (/store?app=1); from the system, a shop's own front opens beside it
            if (Side.Any(s => p == s || p.StartsWith(s + "/") || p == s + ".html") || store && !inStore && u.Query.IndexOf("app=1", StringComparison.Ordinal) < 0) { e.Cancel = true; Beside(e.Uri); }
        }
        void Came(object o, CoreWebView2NavigationCompletedEventArgs e)
        {
            string at = web.CoreWebView2.Source;
            if (at.StartsWith(Host.Ui, StringComparison.Ordinal)) { Uncover(); return; }
            if (e.IsSuccess || e.HttpStatusCode != 0 || e.WebErrorStatus == CoreWebView2WebErrorStatus.OperationCanceled || e.WebErrorStatus == CoreWebView2WebErrorStatus.ConnectionAborted && e.HttpStatusCode != 0) { off = off && !e.IsSuccess; if (at.IndexOf("/store", StringComparison.Ordinal) > 0) Go(null); return; }
            off = true; retry.Start(); web.CoreWebView2.Navigate(Host.Ui + "offline.html");
        }

        void Told(object o, CoreWebView2WebMessageReceivedEventArgs e)
        {
            // only Mivo's own pages may ask the app for anything
            if (!Host.Ours(e.Source)) return;
            var m = Json.Map(e.WebMessageAsJson); if (m == null) return;
            if (Print(m)) return;
            switch (m.Str("t"))
            {
                case "ready": Go(m.TryGetValue("logo", out var to) ? to as Dictionary<string, object> : null); break;
                case "covered": Uncover(); break;
                case "bars":
                    var c = Color.FromArgb(m.Num("r") & 255, m.Num("g") & 255, m.Num("b") & 255); bool dark = m.Yes("dark");
                    Words.Lang = m.Str("lang"); Host.Bar(this, c, dark);
                    if (dark != Kept.Now.dark || Kept.Now.bar == null || Color.FromArgb(Kept.Now.bar[0], Kept.Now.bar[1], Kept.Now.bar[2]) != c) { Kept.Now.dark = dark; Kept.Now.bar = new[] { (int)c.R, c.G, c.B }; Kept.Save(); BackColor = web.DefaultBackgroundColor = Host.Ground(dark); }
                    break;
                case "printers": BeginInvoke((Action)printing.Choose); break;
                case "drawer": Tell(new { t = "drawer", p = Printers.Guess("receipt"), ps = Printers.Names().Take(40).ToArray(), menu = Words.T("m.printers") }); break;
                case "off": Tell(new { words = Words.Set(), lang = Words.Lang, dark = Kept.Now.dark, online = NetworkInterface.GetIsNetworkAvailable() }); break;
                case "again": if (off) Home(); break;
            }
        }
        public bool Print(Dictionary<string, object> m)
        {
            if (m == null || m.Str("t") != "print") return false;
            string html = m.Str("html"), title = m.Str("title"), page = m.Str("page");
            BeginInvoke((Action)(() => printing.Add(html, title, page))); return true; // not from inside the page's own message: a window may open
        }
        void Tell(object m) { try { web.CoreWebView2?.PostWebMessageAsJson(Json.Write(m)); } catch (InvalidOperationException) { } }
        public void Say(string text, string button, string does) => Tell(new { t = "say", text, button, does, rtl = Words.Rtl });

        void Full(bool on)
        {
            if (on == full) return; full = on; SuspendLayout();
            if (on) { wasState = WindowState; was = WindowState == FormWindowState.Normal ? Bounds : RestoreBounds; WindowState = FormWindowState.Normal; FormBorderStyle = FormBorderStyle.None; Bounds = Screen.FromControl(this).Bounds; }
            else { FormBorderStyle = FormBorderStyle.Sizable; Bounds = was; WindowState = wasState; }
            ResumeLayout();
        }
        public bool Key(Keys k)
        {
            if (k == Keys.F11) { if (!web.CoreWebView2.ContainsFullScreenElement) Full(!full); return true; }
            if (k == Keys.F5 && off || k == (Keys.Control | Keys.R)) { if (off) Home(); else web.CoreWebView2.Reload(); return true; }
            if (k == (Keys.Control | Keys.P)) { _ = web.CoreWebView2.ExecuteScriptAsync("window.print()"); return true; }
            if (k == (Keys.Control | Keys.Add) || k == (Keys.Control | Keys.Oemplus)) { web.ZoomFactor = Math.Min(3, web.ZoomFactor + .1); return true; }
            if (k == (Keys.Control | Keys.Subtract) || k == (Keys.Control | Keys.OemMinus)) { web.ZoomFactor = Math.Max(.5, web.ZoomFactor - .1); return true; }
            if (k == (Keys.Control | Keys.D0) || k == (Keys.Control | Keys.NumPad0)) { web.ZoomFactor = 1; return true; }
            return false;
        }

        protected override void OnFormClosing(FormClosingEventArgs e)
        {
            var b = full ? was : WindowState == FormWindowState.Normal ? Bounds : RestoreBounds;
            Kept.Now.at = new[] { b.X, b.Y, b.Width, b.Height }; Kept.Now.max = (full ? wasState : WindowState) == FormWindowState.Maximized; Kept.Save();
            base.OnFormClosing(e);
        }
    }

    static class Keyboard
    {
        /// the few keys the window itself takes; every other key goes to the page untouched
        public static void AcceleratorKeys(this WebView2 web, MainForm f) => web.KeyDown += (o, e) => { if (f.Key(e.KeyData)) { e.Handled = true; e.SuppressKeyPress = true; } };
    }
}
