using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;

namespace Mivo
{
    /// Prints what the page asked to print. The first time, a small window asks which printer; after that a receipt or a label goes
    /// straight to it, with no window at all, as a cashier needs. Every paper is laid out by a web view nobody sees and handed to
    /// Windows' own printer driver, so the driver's settings (the cutter, the drawer) stay as the shop set them.
    sealed class Printing
    {
        sealed class Sheet { public string Html, Title; public Paper Paper; public string Name => Title; }
        readonly MainForm owner; readonly Queue<Sheet> line = new Queue<Sheet>(); bool busy; CoreWebView2Controller back;
        public Printing(MainForm f) { owner = f; }

        public void Add(string html, string title, string page)
        {
            if (string.IsNullOrEmpty(html) || line.Count > 50) return;
            string t = Regex.Replace(string.IsNullOrWhiteSpace(title) ? "Mivo" : title, @"[/\\:?%*|""<>\r\n\t]", "-").Trim(); if (t.Length > 80) t = t.Substring(0, 80);
            line.Enqueue(new Sheet { Html = html, Title = t, Paper = new Paper(html, page) });
            if (!busy) Run();
        }

        async void Run()
        {
            busy = true;
            try { while (line.Count > 0 && !owner.IsDisposed) await One(line.Dequeue()); }
            finally { busy = false; }
        }

        async Task One(Sheet s)
        {
            string kind = s.Paper.Kind;
            Kept.Now.print.TryGetValue(kind, out var way);
            string printer = way?.printer ?? ""; bool there = printer != "" && Printers.Names().Contains(printer), again = false;
            while (true)
            {
                int copies = 1;
                if (!there || !way.direct || again)
                {
                    using (var w = new PrintForm(s.Html, s.Title, s.Paper, there ? printer : Printers.Guess(kind), way?.direct ?? kind != "page", again ? Words.T("t.fail").Replace("%p", printer) : ""))
                    {
                        w.ShowDialog(owner);
                        if (w.Chose == "pdf") { await Pdf(s); return; }
                        if (w.Chose != "print" || w.Printer == "") return;
                        printer = w.Printer; copies = w.Copies; there = true;
                        Kept.Now.print[kind] = way = new Kept.Way { printer = printer, direct = w.Direct }; Kept.Save();
                    }
                }
                bool ok;
                try { ok = await Send(s, printer, kind, copies); }
                catch (Exception x) when (x is ArgumentException || x is System.Runtime.InteropServices.COMException || x is InvalidOperationException) { ok = false; Drop(); }
                if (ok) { owner.Say(Words.T("t.sent").Replace("%p", printer), Words.T("t.change"), "printers"); Watch(printer); return; }
                again = true;
            }
        }

        /// a printer that is off or out of paper takes the job and stays silent: say so after a while
        async void Watch(string printer)
        {
            for (int i = 0; i < 12; i++) { await Task.Delay(1000); if (await Task.Run(() => Printers.Empty(printer))) return; }
            if (!owner.IsDisposed) owner.Say(Words.T("t.stuck").Replace("%p", printer), Words.T("t.change"), "printers");
        }

        async Task<double> Lay(Sheet s)
        {
            if (back == null)
            {
                back = await (await Host.Env).CreateCoreWebView2ControllerAsync(owner.Handle);
                back.IsVisible = false; back.ShouldDetectMonitorScaleChanges = false; back.RasterizationScale = 1;
                var c = back.CoreWebView2; c.Settings.IsScriptEnabled = false; c.Settings.AreDefaultScriptDialogsEnabled = false; c.Settings.IsBuiltInErrorPageEnabled = false;
                // under Mivo's own address, so the paper finds the shop's logo and the letters; the paper itself may run nothing
                c.AddWebResourceRequestedFilter(Host.Ui + "paper*", CoreWebView2WebResourceContext.All);
                c.WebResourceRequested += (o, e) => { if (html != null && e.Request.Uri.StartsWith(Host.Ui + "paper", StringComparison.Ordinal)) e.Response = c.Environment.CreateWebResourceResponse(new MemoryStream(System.Text.Encoding.UTF8.GetBytes(html)), 200, "OK", "Content-Type: text/html; charset=utf-8\r\nCache-Control: no-store"); };
                c.NewWindowRequested += (o, e) => e.Handled = true;
                c.ProcessFailed += (o, e) => Drop();
            }
            html = Paper.Without(s.Html);
            double wide = (s.Paper.Landscape ? s.Paper.Height ?? 297 : s.Paper.Width) - 2 * s.Paper.Margin;
            back.Bounds = new Rectangle(0, 0, (int)Math.Ceiling(wide / 25.4 * 96), 1200);
            var done = new TaskCompletionSource<bool>();
            EventHandler<CoreWebView2NavigationCompletedEventArgs> end = (o, e) => done.TrySetResult(true);
            back.CoreWebView2.NavigationCompleted += end;
            try
            {
                back.CoreWebView2.Navigate(Host.Ui + "paper?" + DateTime.UtcNow.Ticks);
                await Task.WhenAny(done.Task, Task.Delay(8000)); // a logo on a slow line must not hold the customer
                for (int i = 0; ; i++) // the letters and the logo arrive a moment after the text
                {
                    string r = await back.CoreWebView2.ExecuteScriptAsync("(function(){var d=document;return d.fonts.status==='loaded'&&[].every.call(d.images,function(x){return x.complete})||" + (i > 14 ? "true" : "false") + "?Math.ceil(Math.max(d.body.scrollHeight,d.body.getBoundingClientRect().bottom)):-1})()");
                    if (double.TryParse(r, System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out double h) && h >= 0) return Math.Max(h, 40) / 96 * 25.4;
                    if (i > 16) return 60;
                    await Task.Delay(150);
                }
            }
            finally { if (back != null) back.CoreWebView2.NavigationCompleted -= end; }
        }
        string html;
        void Drop() { try { back?.Close(); } catch (InvalidOperationException) { } back = null; }

        CoreWebView2PrintSettings How(Sheet s, double tall, string printer)
        {
            var p = back.CoreWebView2.Environment.CreatePrintSettings(); var a = s.Paper; string kind = a.Kind;
            p.ShouldPrintBackgrounds = true; p.ShouldPrintHeaderAndFooter = false; p.ScaleFactor = 1; p.HeaderTitle = p.FooterUri = "";
            p.MarginTop = p.MarginBottom = p.MarginLeft = p.MarginRight = a.Margin / 25.4;
            p.Orientation = a.Landscape ? CoreWebView2PrintOrientation.Landscape : CoreWebView2PrintOrientation.Portrait;
            p.PageWidth = a.Width / 25.4; p.PageHeight = (kind == "receipt" ? tall + 2 * a.Margin + 3 : a.Height ?? 297) / 25.4;
            if (printer != null)
            {
                p.PrinterName = printer;
                // a printer already set to this paper keeps its own form: receipt drivers know best how long a roll is
                double own = kind == "label" ? 0 : Printers.OwnWidth(printer), off = Math.Abs(own - a.Width);
                p.MediaSize = own > 0 && off <= (kind == "receipt" ? 11 : 3) ? CoreWebView2PrintMediaSize.Default : CoreWebView2PrintMediaSize.Custom;
            }
            return p;
        }

        async Task<bool> Send(Sheet s, string printer, string kind, int copies)
        {
            double tall = await Lay(s); var how = How(s, tall, printer); how.Copies = copies;
            return await back.CoreWebView2.PrintAsync(how) == CoreWebView2PrintStatus.Succeeded;
        }

        async Task Pdf(Sheet s)
        {
            string to;
            using (var d = new SaveFileDialog { FileName = s.Title + ".pdf", Filter = "PDF|*.pdf", DefaultExt = "pdf", AddExtension = true, OverwritePrompt = true })
            { if (d.ShowDialog(owner) != DialogResult.OK) return; to = d.FileName; }
            bool ok;
            try { double tall = await Lay(s); ok = await back.CoreWebView2.PrintToPdfAsync(to, How(s, tall, null)); }
            catch (Exception x) when (x is ArgumentException || x is System.Runtime.InteropServices.COMException || x is InvalidOperationException) { ok = false; Drop(); }
            owner.Say(ok ? Words.T("t.pdf").Replace("%p", Path.GetFileName(to)) : Words.T("t.pdffail"), "", "");
        }

        /// the list of printers, from the account menu
        public void Choose() { using (var w = new PrintForm()) w.ShowDialog(owner); }
    }
}
