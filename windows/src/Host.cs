using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace Mivo
{
    /// What every web view of the app shares: one environment, the app's own small pages, the bridge, and who may open what.
    static class Host
    {
        public const string Home = "https://mivoo.cloud/?app=windows", Ui = "https://mivoo.cloud/api/__app/", Drawer = "http://127.0.0.1:17662/";
        public static readonly string Version = Assembly.GetExecutingAssembly().GetName().Version.ToString(3);
        static Task<CoreWebView2Environment> env;
        public static Task<CoreWebView2Environment> Env => env ?? (env = CoreWebView2Environment.CreateAsync(null, Path.Combine(Kept.Folder, "WebView2"), new CoreWebView2EnvironmentOptions { AreBrowserExtensionsEnabled = false, ScrollBarStyle = CoreWebView2ScrollbarStyle.FluentOverlay }));

        public static bool Ours(string url) => Uri.TryCreate(url, UriKind.Absolute, out Uri u) && u.Scheme == "https" && (u.Host == "mivoo.cloud" || u.Host == "www.mivoo.cloud") && u.IsDefaultPort;
        public static Stream Part(string name) => Assembly.GetExecutingAssembly().GetManifestResourceStream(name);
        static string Text(string name) { using (var r = new StreamReader(Part(name), Encoding.UTF8)) return r.ReadToEnd(); }

        /// a web view for Mivo's pages (site), or for the app's own windows
        public static async Task Ready(WebView2 w, bool site)
        {
            await w.EnsureCoreWebView2Async(await Env);
            var c = w.CoreWebView2; var s = c.Settings;
            s.AreBrowserAcceleratorKeysEnabled = false; // F3, F5, Ctrl+P… belong to the cashier's page
            s.IsStatusBarEnabled = false; s.IsBuiltInErrorPageEnabled = false; s.IsSwipeNavigationEnabled = false; s.IsPasswordAutosaveEnabled = false; s.IsGeneralAutofillEnabled = false;
#if !DEBUG
            s.AreDevToolsEnabled = false;
#endif
            if (site) s.UserAgent += " MivoApp/" + Version + " (Windows)"; else { s.AreDefaultContextMenusEnabled = false; s.IsZoomControlEnabled = false; }
            c.AddWebResourceRequestedFilter(Ui + "*", CoreWebView2WebResourceContext.All);
            if (site) c.AddWebResourceRequestedFilter(Drawer + "*", CoreWebView2WebResourceContext.All);
            c.WebResourceRequested += Answer;
            if (site) await c.AddScriptToExecuteOnDocumentCreatedAsync(Text("bridge.js"));
        }

        // the app's own pages (no internet, the print window) come out of the app itself; and the page's drawer window, which asks
        // the small program public/mivo-drawer.cmd in a browser, is answered here with nothing to download
        static async void Answer(object o, CoreWebView2WebResourceRequestedEventArgs e)
        {
            var c = (CoreWebView2)o; var q = e.Request;
            if (q.Uri.StartsWith(Ui, StringComparison.Ordinal))
            {
                string f = q.Uri.Substring(Ui.Length).Split('?')[0]; var s = Part("ui/" + f);
                e.Response = s == null ? c.Environment.CreateWebResourceResponse(null, 404, "Not found", "") : c.Environment.CreateWebResourceResponse(s, 200, "OK", "Content-Type: " + Type(f) + "\r\nCache-Control: no-store");
                return;
            }
            if (!q.Uri.StartsWith(Drawer, StringComparison.Ordinal)) return;
            string path = q.Uri.Substring(Drawer.Length - 1); string from = c.Source;
            string body = "{\"ok\":false}"; int code = 404;
            using (e.GetDeferral())
            {
                if (!Ours(from)) code = 403;
                else if (q.Method == "GET" && path == "/v1/printers") { code = 200; body = await Task.Run(() => Printers.ForDrawer()); }
                else if (q.Method == "POST" && path == "/v1/open" && q.Content != null)
                {
                    string name; using (var r = new StreamReader(q.Content, Encoding.UTF8)) name = r.ReadToEnd();
                    string why = await Task.Run(() => Printers.OpenDrawer(name));
                    code = why == "" ? 200 : 409; body = why == "" ? "{\"ok\":true}" : "{\"ok\":false,\"reason\":\"" + why + "\"}";
                }
                e.Response = c.Environment.CreateWebResourceResponse(new MemoryStream(Encoding.UTF8.GetBytes(body)), code, "Mivo",
                    "Content-Type: application/json; charset=utf-8\r\nCache-Control: no-store\r\nAccess-Control-Allow-Origin: https://" + (Uri.TryCreate(from, UriKind.Absolute, out Uri u) ? u.Host : "mivoo.cloud"));
            }
        }
        static string Type(string f) => f.EndsWith(".html") ? "text/html; charset=utf-8" : f.EndsWith(".css") ? "text/css; charset=utf-8" : f.EndsWith(".js") ? "text/javascript; charset=utf-8" : f.EndsWith(".woff2") ? "font/woff2" : "application/octet-stream";

        public static void Permissions(object o, CoreWebView2PermissionRequestedEventArgs e)
        {
            // the camera, the microphone and the place are asked for by the web view itself, in Mivo's pages only
            bool may = e.PermissionKind == CoreWebView2PermissionKind.Camera || e.PermissionKind == CoreWebView2PermissionKind.Microphone || e.PermissionKind == CoreWebView2PermissionKind.Geolocation;
            if (!Ours(e.Uri) || !may && e.PermissionKind != CoreWebView2PermissionKind.ClipboardRead && e.PermissionKind != CoreWebView2PermissionKind.MultipleAutomaticDownloads) e.State = CoreWebView2PermissionState.Deny;
        }

        public static readonly Icon Icon = new Icon(Part("mivo.ico"));
        public static Color Ground(bool dark) => dark ? Color.FromArgb(0x0E, 0x0E, 0x0D) : Color.White;

        /// the window's own bar takes the page's colour (Windows 11), or at least its day or night (Windows 10)
        public static void Bar(Form f, Color c, bool dark)
        {
            int d = dark ? 1 : 0, back = ColorTranslator.ToWin32(c), text = dark ? 0xF5F5F5 : 0x1C1E1E;
            DwmSetWindowAttribute(f.Handle, 20, ref d, 4); DwmSetWindowAttribute(f.Handle, 35, ref back, 4); DwmSetWindowAttribute(f.Handle, 36, ref text, 4);
        }
        [DllImport("dwmapi.dll")] static extern int DwmSetWindowAttribute(IntPtr h, int what, ref int v, int size);
    }
}
