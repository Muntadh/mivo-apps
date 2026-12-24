using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace Mivo
{
    /// The small window before the first print of each kind of paper, and the list of printers from the account menu. Drawn by ui/print.html.
    sealed class PrintForm : Form
    {
        public string Chose = "", Printer = ""; public bool Direct; public int Copies = 1;
        readonly WebView2 web = new WebView2 { Dock = DockStyle.Fill, Visible = false };
        readonly Dictionary<string, object> say; bool closed;

        public PrintForm(string html, string title, Paper p, string guess, bool direct, string error) : this(new Dictionary<string, object> {
            ["mode"] = "print", ["html"] = Paper.Without(html), ["title"] = title, ["kind"] = p.Kind, ["w"] = p.Landscape ? p.Height ?? 297 : p.Width, ["h"] = p.Landscape ? p.Width : p.Kind == "receipt" ? 0 : p.Height ?? 0, ["m"] = p.Margin, ["guess"] = guess, ["direct"] = direct, ["error"] = error }) { }
        public PrintForm() : this(new Dictionary<string, object> { ["mode"] = "set" }) { }

        PrintForm(Dictionary<string, object> d)
        {
            say = d; bool set = (string)d["mode"] == "set", dark = Kept.Now.dark;
            Text = set ? Words.T("p.set") : Words.T("p." + d["kind"]); Icon = Host.Icon; ShowInTaskbar = false; MinimizeBox = MaximizeBox = false; StartPosition = FormStartPosition.CenterParent; KeyPreview = true;
            AutoScaleMode = AutoScaleMode.Dpi; AutoScaleDimensions = new SizeF(96, 96); ClientSize = set ? new Size(560, 640) : new Size(840, 660); MinimumSize = new Size(480, 420);
            BackColor = web.DefaultBackgroundColor = dark ? Color.FromArgb(0x16, 0x16, 0x15) : Color.White;
            RightToLeft = Words.Rtl ? RightToLeft.Yes : RightToLeft.No; RightToLeftLayout = false;
            Controls.Add(web);
        }

        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); Host.Bar(this, BackColor, Kept.Now.dark); }
        protected override async void OnShown(EventArgs e)
        {
            base.OnShown(e);
            var area = Screen.FromControl(this).WorkingArea; if (Width > area.Width || Height > area.Height) Bounds = Rectangle.Intersect(new Rectangle(area.X + 8, area.Y + 8, area.Width - 16, area.Height - 16), new Rectangle(area.Location, area.Size));
            try
            {
                await Host.Ready(web, false); if (closed) return;
                web.CoreWebView2.WebMessageReceived += Told;
                web.CoreWebView2.NavigationStarting += (o, a) => { if (!a.Uri.StartsWith(Host.Ui, StringComparison.Ordinal)) a.Cancel = true; };
                web.CoreWebView2.NewWindowRequested += (o, a) => a.Handled = true;
                web.CoreWebView2.Navigate(Host.Ui + "print.html"); web.Visible = true; web.Focus();
            }
            catch (InvalidOperationException) { } catch (System.Runtime.InteropServices.COMException) { Close(); }
        }
        protected override void OnFormClosed(FormClosedEventArgs e) { closed = true; base.OnFormClosed(e); }

        async void Told(object o, CoreWebView2WebMessageReceivedEventArgs e)
        {
            if (!e.Source.StartsWith(Host.Ui, StringComparison.Ordinal)) return;
            var m = Json.Map(e.WebMessageAsJson); if (m == null) return;
            switch (m.Str("t"))
            {
                case "hello":
                    say["words"] = Words.Set(); say["lang"] = Words.Lang; say["dark"] = Kept.Now.dark; say["kept"] = Kept.Now.print;
                    say["guesses"] = new[] { "receipt", "label", "page" }.ToDictionary(k => k, Printers.Guess); say["printers"] = Printers.Names().Select(n => new { n, s = "" }).ToArray();
                    Tell(say);
                    var l = await Printers.List(); if (!closed) Tell(new { t = "state", printers = l });
                    break;
                case "keep":
                    if (Array.IndexOf(new[] { "receipt", "label", "page" }, m.Str("k")) >= 0) { Kept.Now.print[m.Str("k")] = new Kept.Way { printer = m.Str("p"), direct = m.Yes("d") }; Kept.Save(); }
                    break;
                case "props":
                    string n = m.Str("p"); if (Printers.Names().Contains(n)) try { using (Process.Start(new ProcessStartInfo("rundll32.exe", "printui.dll,PrintUIEntry /e /n \"" + n + "\"") { UseShellExecute = false })) { } } catch (System.ComponentModel.Win32Exception) { }
                    break;
                case "print": case "pdf": case "close":
                    Chose = m.Str("t"); Printer = m.Str("p"); Direct = m.Yes("d"); Copies = Math.Max(1, Math.Min(99, m.Num("n", 1))); Close();
                    break;
            }
        }
        void Tell(object o) { try { web.CoreWebView2.PostWebMessageAsJson(Json.Write(o)); } catch (InvalidOperationException) { } }
        protected override bool ProcessCmdKey(ref Message m, Keys k) { if (k == Keys.Escape) { Close(); return true; } return base.ProcessCmdKey(ref m, k); }
    }
}
