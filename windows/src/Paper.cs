using System;
using System.Globalization;
using System.Linq;
using System.Text.RegularExpressions;

namespace Mivo
{
    /// The paper a page asks for in its own @page rule: A4, an 80 or 58 mm receipt as long as its text, or a label. Millimetres.
    sealed class Paper
    {
        public double Width = 210, Margin = 14; public double? Height = 297; public bool Landscape;
        static readonly Regex Rule = new Regex(@"@page[^{]*\{[^}]*\}"), Size = new Regex(@"size:\s*[^;}]+", RegexOptions.IgnoreCase), Edge = new Regex(@"margin:\s*[^;}]+", RegexOptions.IgnoreCase), Mm = new Regex(@"(\d+(?:\.\d+)?)mm");

        public Paper(string html, string page = "")
        {
            // the page's own words first: a browser drops "80mm auto" from the rule it reports
            var m = Rule.Match(html); string rule = m.Success ? m.Value : page ?? "";
            string size = Size.Match(rule).Value;
            if (size != "")
            {
                Landscape = size.IndexOf("landscape", StringComparison.OrdinalIgnoreCase) >= 0;
                var n = Numbers(size);
                if (size.IndexOf("A4", StringComparison.OrdinalIgnoreCase) < 0 && n.Length > 0) { Width = n[0]; Height = n.Length > 1 ? n[1] : (double?)null; Margin = 3; }
            }
            string edge = Edge.Match(rule).Value;
            if (edge != "") Margin = Numbers(edge).DefaultIfEmpty(0).First();
        }
        static double[] Numbers(string s) => Mm.Matches(s).Cast<Match>().Select(x => double.Parse(x.Groups[1].Value, CultureInfo.InvariantCulture)).ToArray();

        /// A roll of 80 or 58 mm, a small label, or a sheet
        public string Kind => (Within(Width, 70, 82) || Within(Width, 56, 58.5)) && (Height ?? 1000) > Width ? "receipt" : Width <= 120 && Height != null && Height <= 200 ? "label" : "page";
        static bool Within(double v, double a, double b) => v >= a && v <= b;
        /// the app sets the paper itself, so the page's own rule must not add its margins a second time
        public static string Without(string html) => Rule.Replace(html, "");
    }
}
