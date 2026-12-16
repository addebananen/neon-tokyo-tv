<#
  Neon Tokyo OS "flaggskeppsprovet": everything at once, zero dropped frames.

  With the Neon Tokyo OS app on the SK3, this plays music in YouTube mode, keeps the Deep Blue
  film and NeonGlass running on Home, and walks the remote across Home, the film app and back for
  a minute, three rounds. It reads the frame timings Android itself keeps (gfxinfo) and the
  display's refresh, and prints PASS only when no round drops a frame past the 60 Hz budget.

  Read-only toward the box's system: it only presses keys and reads counters.
  Run (PowerShell):  .\sk3-flagship.ps1 -Box 192.168.1.50
#>
param([string]$Box = "usb", [int]$Rounds = 3, [int]$Seconds = 60,
      [string]$Out = (Join-Path $env:USERPROFILE "NeonTV\flagship-$(Get-Date -Format yyyyMMdd-HHmm)"))
$ErrorActionPreference = "Stop"
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = (Get-ChildItem "$env:USERPROFILE\platform-tools" -Filter adb.exe -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1).FullName }
if (-not $adb) { throw "adb.exe not found" }
$target = @()
if ($Box -ne "usb") { if ($Box -notmatch ":") { $Box = "${Box}:5555" }; & $adb connect $Box | Out-Null; $target = @("-s", $Box) }
function Sh([string]$c) { (& $adb @target shell $c 2>&1) -join "`n" }
function Key([string[]]$k) { foreach ($x in $k) { Sh "input keyevent $x" | Out-Null; Start-Sleep -Milliseconds 450 } }

$pkg = "com.neontokyo.os"
if ((Sh "pm path $pkg") -notmatch "package:") { throw "Neon Tokyo OS is not installed" }
$out = $Out
New-Item -ItemType Directory -Force -Path $out | Out-Null
Write-Host "Display: $(Sh 'dumpsys display | grep -m1 mActiveMode')" -ForegroundColor Cyan

# Music in the background, as you would have it
Sh "am start -n $pkg/com.lumera.app.youtube.YouTubeActivity --es demo music" | Out-Null
Start-Sleep 8
Key @("MEDIA_PLAY")

$results = @()
for ($r = 1; $r -le $Rounds; $r++) {
  Sh "am start -n $pkg/com.lumera.app.launcher.NeonHomeActivity" | Out-Null
  Start-Sleep 4
  Sh "dumpsys gfxinfo $pkg reset" | Out-Null
  $end = (Get-Date).AddSeconds($Seconds)
  while ((Get-Date) -lt $end) {
    Key @("DPAD_DOWN", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_LEFT", "DPAD_DOWN", "DPAD_RIGHT", "DPAD_UP", "DPAD_UP")
    Sh "am start -n $pkg/com.lumera.app.MainActivity" | Out-Null
    Start-Sleep 2
    Key @("DPAD_RIGHT", "DPAD_RIGHT", "DPAD_DOWN", "DPAD_RIGHT", "BACK")
    Sh "am start -n $pkg/com.lumera.app.launcher.NeonHomeActivity" | Out-Null
    Start-Sleep 2
  }
  $gfx = Sh "dumpsys gfxinfo $pkg"
  Set-Content (Join-Path $out "round-$r-gfxinfo.txt") $gfx
  $total = [int]([regex]::Match($gfx, "Total frames rendered: (\d+)").Groups[1].Value)
  $janky = [int]([regex]::Match($gfx, "Janky frames: (\d+)").Groups[1].Value)
  $p99 = [regex]::Match($gfx, "99th percentile: (\d+)ms").Groups[1].Value
  $results += [pscustomobject]@{ Round = $r; Frames = $total; Dropped = $janky; P99ms = $p99 }
  Write-Host ("Round {0}: {1} frames, {2} dropped, 99th percentile {3} ms" -f $r, $total, $janky, $p99)
}
$results | Format-Table | Out-String | Set-Content (Join-Path $out "summary.txt")
$results | Export-Csv (Join-Path $out "results.csv") -NoTypeInformation
if (($results | Measure-Object Dropped -Sum).Sum -eq 0) { Write-Host "PASS: everything at once, no dropped frames" -ForegroundColor Green }
else { Write-Host "Dropped frames found, details in $out" -ForegroundColor Yellow }
