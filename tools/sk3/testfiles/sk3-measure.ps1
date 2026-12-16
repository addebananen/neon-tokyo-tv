<#
  Neon Tokyo OS: plays every SK3 test file in Neon's own player and measures what really happens.

  For each file: the TV mode the box switched to (and that it never goes above 60 Hz for Dolby
  Vision), which decoder played it (hardware or not), HDR as the player saw it and as the HDMI
  output reports it, whether the sound went out packed (passthrough), dropped frames, and whether
  the mode went back to the UI's 60 Hz afterwards. Writes results.csv and a log per file.

  Before: Neon Tokyo OS on the box; open its film app once and pick a profile (it stays in it).
  Read-only toward the box's system: the files stream from this PC (adb reverse), it presses keys
  and reads counters.
  Run (PowerShell):  .\sk3-measure.ps1 -Box 192.168.1.50   [-Only dv81] [-Seconds 20]
#>
param([string]$Box = "usb", [string]$Only = "", [int]$Seconds = 20,
      [string]$Files = (Join-Path $env:USERPROFILE "NeonTV\testfiles"),
      [string]$Out = (Join-Path $env:USERPROFILE "NeonTV\measure-$(Get-Date -Format yyyyMMdd-HHmm)"))
$ErrorActionPreference = "Stop"
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = (Get-ChildItem "$env:USERPROFILE\platform-tools" -Filter adb.exe -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1).FullName }
if (-not $adb) { throw "adb.exe not found" }
$target = @()
if ($Box -ne "usb") { if ($Box -notmatch ":") { $Box = "${Box}:5555" }; & $adb connect $Box | Out-Null; $target = @("-s", $Box) }
function Sh([string]$c) { (& $adb @target shell $c 2>&1) -join "`n" }
function Su([string]$c) { $r = Sh "su -c '$c'"; if ($r -match "not found|denied") { $r = Sh $c }; $r }

$pkg = "com.neontokyo.os"
if ((Sh "pm path $pkg") -notmatch "package:") { throw "Neon Tokyo OS is not installed" }

# 1. The files, downloaded once from the sk3-testfiles pre-release
$base = "https://github.com/addebananen/neon-tokyo-tv/releases/download/sk3-testfiles"
New-Item -ItemType Directory -Force -Path $Files | Out-Null
$manifestPath = Join-Path $Files "manifest.csv"
if (-not (Test-Path $manifestPath)) { Invoke-WebRequest "$base/manifest.csv" -OutFile $manifestPath -UseBasicParsing }
$manifest = Import-Csv $manifestPath
foreach ($m in $manifest) {
  $p = Join-Path $Files $m.file
  if (-not (Test-Path $p)) { Write-Host "downloading $($m.file)"; Invoke-WebRequest "$base/$($m.file)" -OutFile $p -UseBasicParsing }
}
# Your own files (Atmos, DTS:X, DV profile 5/7) in the same folder play too, with no expectations
$known = $manifest.file
$own = Get-ChildItem $Files -File | Where-Object { $_.Extension -match "mkv|mp4|m2ts|ts|webm" -and $known -notcontains $_.Name }
$list = @($manifest) + @($own | ForEach-Object { [pscustomobject]@{ file = $_.Name; video = ""; fps = ""; hdr = ""; audio = ""; passthrough = "" } })
if ($Only) { $list = $list | Where-Object { $_.file -match $Only } }

$out = $Out
New-Item -ItemType Directory -Force -Path $out | Out-Null
# The files are served from the PC: a small web server on localhost, which the box reaches as its own
# localhost through adb reverse (USB or wireless). Neon streams them like any film.
$port = 47420
Add-Type -TypeDefinition @"
using System; using System.IO; using System.Net; using System.Threading;
public static class NeonFileServer {
  public static HttpListener Start(string root, int port) {
    var l = new HttpListener(); l.Prefixes.Add("http://localhost:" + port + "/"); l.Start();
    var t = new Thread(delegate() {
      while (l.IsListening) {
        HttpListenerContext c;
        try { c = l.GetContext(); } catch { break; }
        ThreadPool.QueueUserWorkItem(delegate(object o) { Serve(root, (HttpListenerContext)o); }, c);
      }
    });
    t.IsBackground = true; t.Start();
    return l;
  }
  static void Serve(string root, HttpListenerContext c) {
    try {
      string name = Uri.UnescapeDataString(c.Request.Url.AbsolutePath.TrimStart('/'));
      string path = Path.Combine(root, name);
      if (name.Contains("..") || name.Contains("/") || name.Contains("\\") || !File.Exists(path)) { c.Response.StatusCode = 404; return; }
      using (var fs = File.OpenRead(path)) {
        long len = fs.Length, start = 0, end = len - 1;
        string range = c.Request.Headers["Range"];
        if (range != null && range.StartsWith("bytes=")) {
          string[] p = range.Substring(6).Split('-');
          if (p[0].Length > 0) start = long.Parse(p[0]);
          if (p.Length > 1 && p[1].Length > 0) end = Math.Min(long.Parse(p[1]), len - 1);
          c.Response.StatusCode = 206;
          c.Response.AddHeader("Content-Range", "bytes " + start + "-" + end + "/" + len);
        }
        c.Response.AddHeader("Accept-Ranges", "bytes");
        c.Response.ContentType = "application/octet-stream";
        c.Response.ContentLength64 = end - start + 1;
        fs.Seek(start, SeekOrigin.Begin);
        var buf = new byte[1 << 20]; long left = end - start + 1;
        while (left > 0) {
          int n = fs.Read(buf, 0, (int)Math.Min(buf.Length, left));
          if (n <= 0) break;
          c.Response.OutputStream.Write(buf, 0, n); left -= n;
        }
      }
    } catch { } finally { try { c.Response.Close(); } catch { } }
  }
}
"@
$server = [NeonFileServer]::Start($Files, $port)
& $adb @target reverse "tcp:$port" "tcp:$port" | Out-Null

# The display's mode now: mActiveModeId, looked up in the list of modes the same dump prints
function Mode { Sh "dumpsys display" }
function Hz([string]$t) {
  $id = [regex]::Match($t, "mActiveModeId=(\d+)").Groups[1].Value
  $m = if ($id) { [regex]::Match($t, "\{id=$id, width=\d+, height=\d+, fps=([0-9.]+)") } else { [regex]::Match($t, "fps=([0-9.]+)") }
  if ($m.Success) { [math]::Round([double]$m.Groups[1].Value, 3) } else { 0 }
}
function Size([string]$t) {
  $id = [regex]::Match($t, "mActiveModeId=(\d+)").Groups[1].Value
  $m = [regex]::Match($t, "\{id=$id, width=(\d+), height=(\d+)")
  if ($m.Success) { "$($m.Groups[1].Value)x$($m.Groups[2].Value)" } else { "?" }
}
function Near([double]$a, [double]$b) { [math]::Abs($a - $b) -le [math]::Max(0.08, $b * 0.003) }
$uiMode = Mode
Write-Host "UI mode: $(Size $uiMode) @ $(Hz $uiMode) Hz" -ForegroundColor Cyan

$rows = @()
foreach ($m in $list) {
  $f = $m.file
  Write-Host "`n== $f" -ForegroundColor Yellow
  & $adb @target logcat -c
  $url = "http://localhost:$port/" + [Uri]::EscapeDataString($f)
  Sh "am start -n $pkg/com.lumera.app.MainActivity --es nt_play '$url'" | Out-Null
  Start-Sleep $Seconds
  $mode = Mode
  $hdmi = Su "cat /sys/kernel/debug/dri/0/summary 2>/dev/null | grep -iE 'eotf|color|bus_format' | head -6"
  $audioOut = Sh "dumpsys media.audio_flinger | grep -iE 'format|Output thread' | head -12"
  & $adb @target shell input keyevent BACK
  Start-Sleep 4
  $after = Mode
  $log = (& $adb @target logcat -d -s NeonSignal:* NeonMode:* NeonDecoders:* MediaCodecVideoRenderer:* ExoPlayerImplInternal:E 2>&1) -join "`n"
  Set-Content (Join-Path $out "$f.log") "$log`n`n== mode while playing`n$(Size $mode) @ $(Hz $mode) Hz`n== HDMI`n$hdmi`n== audio out`n$audioOut`n== mode after`n$(Size $after) @ $(Hz $after) Hz"

  $fmt = ([regex]::Matches($log, "NeonSignal.*format (.*)") | Select-Object -Last 1)
  $end = [regex]::Match($log, "NeonSignal.*end .* dropped=(\d+)")
  $line = if ($fmt) { $fmt.Groups[1].Value } else { "" }
  $decoder = [regex]::Match($line, "decoder=(\S+)").Groups[1].Value
  $hdr = [regex]::Match($line, "hdr=(\S+)").Groups[1].Value
  $pass = [regex]::Match($line, "passthrough=(\S+)").Groups[1].Value
  $hz = Hz $mode; $hzAfter = Hz $after; $uiHz = Hz $uiMode
  $notes = @()
  if (-not $line) { $notes += "did not play (open the film app and pick a profile first?)" }
  if ($decoder -match "^(c2\.android|OMX\.google)" ) { $notes += "SOFTWARE decoder" }
  if ($m.fps) {
    $fps = [double]$m.fps
    if (-not ((Near $hz $fps) -or (Near $hz ($fps * 2)) -or (Near $hz ($fps * 2.5)))) { $notes += "TV at $hz Hz for $fps fps" }
  }
  if ($m.hdr -eq "dolby-vision" -and $hz -gt 61) { $notes += "DV above 60 Hz" }
  if ($m.hdr -and $hdr -and $hdr -ne $m.hdr) { $notes += "player saw $hdr, file is $($m.hdr)" }
  if ($m.passthrough -eq "true" -and $pass -ne "true") { $notes += "sound decoded, not passed through" }
  if ($end.Success -and [int]$end.Groups[1].Value -gt 0) { $notes += "$($end.Groups[1].Value) dropped frames" }
  if (-not (Near $hzAfter $uiHz)) { $notes += "mode stayed at $hzAfter Hz after the film" }
  $ok = if ($notes.Count -eq 0) { "PASS" } else { "CHECK" }
  $color = if ($ok -eq "PASS") { "Green" } else { "Red" }
  Write-Host "$ok  TV $hz Hz, decoder $decoder, hdr $hdr, passthrough $pass  $($notes -join '; ')" -ForegroundColor $color
  $rows += [pscustomobject]@{ file = $f; result = $ok; tv_hz = $hz; decoder = $decoder; hdr = $hdr; passthrough = $pass
    dropped = $end.Groups[1].Value; hz_after = $hzAfter; notes = ($notes -join "; ") }
}
$server.Stop()
& $adb @target reverse --remove "tcp:$port" | Out-Null
$rows | Export-Csv (Join-Path $out "results.csv") -NoTypeInformation -Encoding UTF8
$rows | Format-Table file, result, tv_hz, decoder, hdr, passthrough, dropped, notes -AutoSize | Out-String -Width 220 | Tee-Object (Join-Path $out "results.txt")
Write-Host "Saved in $out" -ForegroundColor Cyan
