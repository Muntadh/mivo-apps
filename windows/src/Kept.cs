using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using System.Web.Script.Serialization;

namespace Mivo
{
    /// What the app remembers on this computer: the window, the language, and a printer for each kind of paper.
    sealed class Kept
    {
        public string lang; public bool dark, max; public int[] at; public int[] bar;
        public Dictionary<string, Way> print = new Dictionary<string, Way>();
        public sealed class Way { public string printer; public bool direct; }

        public static Kept Now = new Kept();
        public static readonly string Folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Mivo");
        static readonly string Where = Path.Combine(Folder, "app.json");

        public static void Load()
        {
            try { Now = Json.Read<Kept>(File.ReadAllText(Where, Encoding.UTF8)) ?? new Kept(); }
            catch (Exception) { Now = new Kept(); } // the first start, or a file that was cut off: begin afresh
            if (Now.print == null) Now.print = new Dictionary<string, Way>();
        }
        public static void Save()
        {
            try
            {
                Directory.CreateDirectory(Folder);
                string t = Where + ".new"; File.WriteAllText(t, Json.Write(Now), Encoding.UTF8);
                if (File.Exists(Where)) File.Replace(t, Where, null); else File.Move(t, Where);
            }
            catch (IOException) { } catch (UnauthorizedAccessException) { }
        }
    }

    static class Json
    {
        static JavaScriptSerializer S => new JavaScriptSerializer { MaxJsonLength = int.MaxValue, RecursionLimit = 32 };
        public static string Write(object o) => S.Serialize(o);
        public static T Read<T>(string s) => S.Deserialize<T>(s);
        public static Dictionary<string, object> Map(string s) { try { return S.DeserializeObject(s) as Dictionary<string, object>; } catch (ArgumentException) { return null; } catch (InvalidOperationException) { return null; } }
        public static string Str(this Dictionary<string, object> d, string k) => d.TryGetValue(k, out var v) ? v as string ?? "" : "";
        public static bool Yes(this Dictionary<string, object> d, string k) => d.TryGetValue(k, out var v) && v is bool b && b;
        public static int Num(this Dictionary<string, object> d, string k, int or = 0) { try { return d.TryGetValue(k, out var v) && v != null ? Convert.ToInt32(v) : or; } catch (Exception) { return or; } }
    }
}
