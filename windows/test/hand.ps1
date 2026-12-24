# The test's eyes and hands on the test Windows. Reads one order a line:  shot <file> | keys <SendKeys text> | size <w> <h> | title | close | start
param($App)
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
Add-Type @'
using System; using System.Text; using System.Runtime.InteropServices;
public class D {
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int c);
  [DllImport("user32.dll")] public static extern bool MoveWindow(IntPtr h, int x, int y, int w, int t, bool r);
}
'@
[void][D]::SetProcessDPIAware()
function Main { (Get-Process Mivo -ErrorAction SilentlyContinue | Where-Object MainWindowHandle | Select-Object -First 1).MainWindowHandle }
[Console]::InputEncoding = [Text.Encoding]::UTF8; [Console]::OutputEncoding = New-Object Text.UTF8Encoding $false
while ($null -ne ($l = [Console]::In.ReadLine())) {
  $o, $a = $l -split ' ', 2; $r = 'ok'
  try {
    switch ($o) {
      'shot' { $b = [Windows.Forms.Screen]::PrimaryScreen.Bounds; $i = New-Object Drawing.Bitmap $b.Width, $b.Height; $g = [Drawing.Graphics]::FromImage($i); $g.CopyFromScreen($b.Location, [Drawing.Point]::Empty, $b.Size); $i.Save($a, 'Png'); $g.Dispose(); $i.Dispose(); $r = "ok $($b.Width)x$($b.Height)" }
      'keys' { [Windows.Forms.SendKeys]::SendWait($a) }
      'front' { $h = Main; [void][D]::SetForegroundWindow($h) }
      'size' { $w, $t = $a -split ' '; $h = Main; [void][D]::ShowWindow($h, 9); [void][D]::MoveWindow($h, 0, 0, [int]$w, [int]$t, $true) }
      'max' { [void][D]::ShowWindow((Main), 3) }
      'title' { $s = New-Object Text.StringBuilder 300; [void][D]::GetWindowText([D]::GetForegroundWindow(), $s, 300); $r = "ok $s" }
      'close' { Get-Process Mivo -ErrorAction SilentlyContinue | ForEach-Object { [void]$_.CloseMainWindow() }; foreach ($i in 1..40) { if (-not (Get-Process Mivo -ErrorAction SilentlyContinue)) { break }; Start-Sleep -Milliseconds 250 }; $r = "ok $(@(Get-Process Mivo -ErrorAction SilentlyContinue).Count)" }
      'start' { Start-Process explorer.exe "shell:AppsFolder\$App" }
      'count' { $r = "ok $(@(Get-Process Mivo -ErrorAction SilentlyContinue).Count)" }
      'jobs' { $r = "ok $(@(Get-PrintJob -PrinterName $a -ErrorAction SilentlyContinue).Count)" }
      'clear' { Get-PrintJob -PrinterName $a | Remove-PrintJob }
    }
  } catch { $r = "no $($_.Exception.Message -replace '\s+', ' ')" }
  [Console]::Out.WriteLine($r); [Console]::Out.Flush()
}
