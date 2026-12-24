using System;
using System.Diagnostics;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;

namespace Mivo
{
    static class Program
    {
        const string One = @"Local\MivoApp", Wake = @"Local\MivoAppShow";

        [STAThread]
        static void Main()
        {
            using (var one = new Mutex(true, One, out bool first))
            using (var wake = new EventWaitHandle(false, EventResetMode.AutoReset, Wake))
            {
                if (!first) { wake.Set(); return; } // the window that is already open comes to the front
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                Kept.Load();
                if (!HasWebView()) return;
                using (var f = new MainForm())
                {
                    var w = ThreadPool.RegisterWaitForSingleObject(wake, (o, late) => { try { f.BeginInvoke((Action)f.ComeForward); } catch (InvalidOperationException) { } }, null, -1, false);
                    Application.Run(f);
                    w.Unregister(null);
                }
                GC.KeepAlive(one);
            }
        }

        /// The window that draws the pages is part of Windows 11 and comes to Windows 10 with Edge. On a Windows 10 that never got it, say so and lead there.
        static bool HasWebView()
        {
            try { if (!string.IsNullOrEmpty(CoreWebView2Environment.GetAvailableBrowserVersionString())) return true; }
            catch (WebView2RuntimeNotFoundException) { }
            var rtl = Words.Rtl ? MessageBoxOptions.RtlReading | MessageBoxOptions.RightAlign : 0;
            if (MessageBox.Show(Words.T("wv"), "Mivo", MessageBoxButtons.OKCancel, MessageBoxIcon.Information, MessageBoxDefaultButton.Button1, rtl) == DialogResult.OK)
                Out.Open("https://developer.microsoft.com/microsoft-edge/webview2/consumer/");
            return false;
        }
    }

    /// Everything that is not Mivo opens outside the app: the browser, WhatsApp, the phone, the mail.
    static class Out
    {
        static readonly string[] Ways = { "https", "http", "tel", "mailto", "sms", "whatsapp" };
        public static void Open(string url)
        {
            if (!Uri.TryCreate(url, UriKind.Absolute, out Uri u) || Array.IndexOf(Ways, u.Scheme) < 0) return;
            try { using (Process.Start(new ProcessStartInfo(u.AbsoluteUri) { UseShellExecute = true })) { } }
            catch (System.ComponentModel.Win32Exception) { } // no program for it on this computer
        }
    }
}
