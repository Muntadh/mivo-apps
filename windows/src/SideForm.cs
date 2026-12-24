using System;
using System.Drawing;
using System.Windows.Forms;
using Microsoft.Web.WebView2.WinForms;

namespace Mivo
{
    /// A page of Mivo's that is not the system itself (privacy, help, a shop's front, a customer's statement): its own window beside it.
    sealed class SideForm : Form
    {
        readonly WebView2 web = new WebView2 { Dock = DockStyle.Fill }; readonly string url; readonly MainForm main;
        public SideForm(MainForm f, string to)
        {
            main = f; url = to; Text = "Mivo"; Icon = Host.Icon; StartPosition = FormStartPosition.CenterParent;
            AutoScaleMode = AutoScaleMode.Dpi; AutoScaleDimensions = new SizeF(96, 96); ClientSize = new Size(1080, 760); MinimumSize = new Size(420, 420);
            BackColor = web.DefaultBackgroundColor = Host.Ground(Kept.Now.dark); Controls.Add(web);
        }
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); Host.Bar(this, BackColor, Kept.Now.dark); }
        protected override async void OnLoad(EventArgs e)
        {
            base.OnLoad(e);
            try
            {
                await Host.Ready(web, true); var c = web.CoreWebView2;
                c.PermissionRequested += Host.Permissions;
                c.DocumentTitleChanged += (o, a) => Text = string.IsNullOrWhiteSpace(c.DocumentTitle) ? "Mivo" : c.DocumentTitle;
                c.WebMessageReceived += (o, a) => { if (Host.Ours(a.Source)) main.Print(Json.Map(a.WebMessageAsJson)); };
                c.NavigationStarting += (o, a) =>
                {
                    if (!Host.Ours(a.Uri)) { if (!a.Uri.StartsWith("about:")) { a.Cancel = true; Out.Open(a.Uri); } }
                    else if (new Uri(a.Uri).AbsolutePath == "/") { a.Cancel = true; BeginInvoke((Action)Close); } // the side page's own way home closes it
                };
                c.NewWindowRequested += (o, a) => { a.Handled = true; if (Host.Ours(a.Uri)) c.Navigate(a.Uri); else Out.Open(a.Uri); };
                c.WindowCloseRequested += (o, a) => Close();
                c.NavigationCompleted += (o, a) => { if (!a.IsSuccess && a.HttpStatusCode == 0 && a.WebErrorStatus != Microsoft.Web.WebView2.Core.CoreWebView2WebErrorStatus.OperationCanceled) c.Navigate(Host.Ui + "offline.html?side"); };
                c.Navigate(url);
            }
            catch (InvalidOperationException) { } catch (System.Runtime.InteropServices.COMException) { Close(); }
        }
    }
}
