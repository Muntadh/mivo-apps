using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Drawing.Printing;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;

namespace Mivo
{
    /// Windows' own printers: which there are, how they are, and the pulse that opens the cash drawer plugged into the receipt printer.
    static class Printers
    {
        // the only bytes this app ever sends to a printer by itself: the drawer pulse, on each of the two pins a drawer can be wired to
        static readonly byte[] Pulse = { 0x1B, 0x70, 0x00, 0x19, 0xFA, 0x1B, 0x70, 0x01, 0x19, 0xFA };
        static readonly Regex Paperless = new Regex("pdf|xps|onenote|fax|anydesk", RegexOptions.IgnoreCase),
            Label = new Regex(@"xp-?[34]\d\d|label|zebra|zdesigner|ملصق", RegexOptions.IgnoreCase), Roll = new Regex(@"xp-?\d|80|58|pos|therm|receipt|tm-|وصل", RegexOptions.IgnoreCase);

        public static string[] Names() { try { return PrinterSettings.InstalledPrinters.Cast<string>().ToArray(); } catch (Win32Exception) { return new string[0]; } } // the print service is switched off
        static string Default() { try { return new PrinterSettings().PrinterName; } catch (Win32Exception) { return ""; } }

        /// the likeliest printer for a kind of paper; "" when only PDF writers are there
        public static string Guess(string kind)
        {
            string d = Default(); var real = Names().Where(p => !Paperless.IsMatch(p)).ToArray();
            Func<string, bool> fit = p => kind == "label" ? Label.IsMatch(p) : kind == "receipt" ? !Label.IsMatch(p) && Roll.IsMatch(p) : !Label.IsMatch(p) && !Roll.IsMatch(p);
            return real.FirstOrDefault(p => p == d && fit(p)) ?? real.FirstOrDefault(fit) ?? real.FirstOrDefault(p => p == d) ?? real.FirstOrDefault() ?? "";
        }

        /// ready, off, paper or trouble; "" when Windows does not say in time (a printer on a sleeping network)
        public static async Task<Dictionary<string, object>[]> List()
        {
            string d = Default();
            return await Task.WhenAll(Names().Select(async n =>
            {
                var t = Task.Run(() => State(n));
                string s = await Task.WhenAny(t, Task.Delay(1500)) == t ? t.Result : "";
                return new Dictionary<string, object> { ["n"] = n, ["d"] = n == d, ["s"] = s };
            }));
        }
        /// the list as the page's drawer window expects it (the same words as public/mivo-drawer.cmd in Mivo-web)
        public static string ForDrawer() { string d = Default(); return Json.Write(new { ok = true, v = 1, printers = Names().Select(n => new { n, d = n == d }) }); }

        public static string State(string name)
        {
            if (!OpenPrinter(name, out IntPtr h, IntPtr.Zero)) return "off";
            try
            {
                GetPrinter(h, 2, IntPtr.Zero, 0, out int need);
                if (need == 0) return "";
                IntPtr m = Marshal.AllocHGlobal(need);
                try
                {
                    if (!GetPrinter(h, 2, m, need, out need)) return "";
                    int at = IntPtr.Size * 13; // attributes, priority, default priority, start, until, status, jobs
                    int attr = Marshal.ReadInt32(m, at), st = Marshal.ReadInt32(m, at + 20);
                    return Said(st, (attr & 0x400) != 0);
                }
                finally { Marshal.FreeHGlobal(m); }
            }
            finally { ClosePrinter(h); }
        }
        static string Said(int st, bool offline) => (st & 0x10) != 0 ? "paper" : offline || (st & (0x80 | 0x1000)) != 0 ? "off" : (st & (0x2 | 0x8 | 0x40 | 0x400000 | 0x100000)) != 0 ? "trouble" : "ready";

        /// true once nothing of ours is waiting any more. A printer that is off or out of paper keeps the job
        public static bool Empty(string name)
        {
            if (!OpenPrinter(name, out IntPtr h, IntPtr.Zero)) return true;
            try { EnumJobs(h, 0, 64, 1, IntPtr.Zero, 0, out int need, out _); return need == 0; }
            finally { ClosePrinter(h); }
        }

        /// "" when the pulse left for the printer. A pulse the printer did not take within four seconds is withdrawn,
        /// so a printer that is switched on an hour later does not open the drawer by itself.
        public static string OpenDrawer(string name)
        {
            if (Array.IndexOf(Names(), name) < 0) return "gone";
            if (!OpenPrinter(name, out IntPtr h, IntPtr.Zero)) return "printer";
            try
            {
                int job = StartDocPrinter(h, 1, new DOC_INFO_1 { pDocName = "Mivo drawer", pDatatype = "RAW" });
                if (job == 0) return "printer";
                bool sent = StartPagePrinter(h) && WritePrinter(h, Pulse, Pulse.Length, out int n) && n == Pulse.Length && EndPagePrinter(h);
                if (!EndDocPrinter(h) || !sent) { SetJob(h, job, 0, IntPtr.Zero, 5); return "printer"; }
                for (int i = 0; i < 80; i++)
                {
                    int st = JobStatus(h, job);
                    if (st < 0 || (st & 0x1180) != 0) return ""; // left the queue, printed, or complete
                    Thread.Sleep(50);
                }
                SetJob(h, job, 0, IntPtr.Zero, 5); // JOB_CONTROL_DELETE
                return "printer";
            }
            finally { ClosePrinter(h); }
        }
        static int JobStatus(IntPtr h, int job)
        {
            GetJob(h, job, 1, IntPtr.Zero, 0, out int need);
            if (need == 0) return -1;
            IntPtr m = Marshal.AllocHGlobal(need);
            try { return GetJob(h, job, 1, m, need, out _) ? Marshal.ReadInt32(m, IntPtr.Size * 7) & 0x7FFFFFFF : -1; }
            finally { Marshal.FreeHGlobal(m); }
        }

        /// the width of the paper the printer itself is set to, in millimetres; 0 when it does not say
        public static double OwnWidth(string name)
        {
            try { var s = new PrinterSettings { PrinterName = name }; return s.IsValid ? s.DefaultPageSettings.PaperSize.Width * .254 : 0; } catch (Win32Exception) { return 0; } catch (InvalidPrinterException) { return 0; }
        }

        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
        class DOC_INFO_1 { public string pDocName; public string pOutputFile; public string pDatatype; }
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, EntryPoint = "OpenPrinterW", SetLastError = true)] static extern bool OpenPrinter(string name, out IntPtr h, IntPtr def);
        [DllImport("winspool.drv", SetLastError = true)] static extern bool ClosePrinter(IntPtr h);
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, EntryPoint = "GetPrinterW", SetLastError = true)] static extern bool GetPrinter(IntPtr h, int level, IntPtr m, int size, out int need);
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, EntryPoint = "EnumJobsW", SetLastError = true)] static extern bool EnumJobs(IntPtr h, int first, int n, int level, IntPtr m, int size, out int need, out int got);
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, EntryPoint = "StartDocPrinterW", SetLastError = true)] static extern int StartDocPrinter(IntPtr h, int level, [In] DOC_INFO_1 d);
        [DllImport("winspool.drv", SetLastError = true)] static extern bool EndDocPrinter(IntPtr h);
        [DllImport("winspool.drv", SetLastError = true)] static extern bool StartPagePrinter(IntPtr h);
        [DllImport("winspool.drv", SetLastError = true)] static extern bool EndPagePrinter(IntPtr h);
        [DllImport("winspool.drv", SetLastError = true)] static extern bool WritePrinter(IntPtr h, byte[] b, int n, out int written);
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, EntryPoint = "GetJobW", SetLastError = true)] static extern bool GetJob(IntPtr h, int job, int level, IntPtr m, int size, out int need);
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, EntryPoint = "SetJobW", SetLastError = true)] static extern bool SetJob(IntPtr h, int job, int level, IntPtr m, int command);
    }
}
