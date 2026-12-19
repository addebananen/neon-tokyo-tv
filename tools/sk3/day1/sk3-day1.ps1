<#
  Neon Tokyo OS, day 1 on the Ugoos SK3. READ-ONLY: this script never writes to the box.

  It saves, to a folder on the PC:
    1. a copy of every partition (except userdata), each with a SHA-256 checked on BOTH sides
    2. a baseline report: props, display/HDMI modes, decoders, HDR/DV caps, SELinux, packages

  Before you run it, on the box:
    - Settings > About > press Build 7 times, then turn on USB debugging (or network ADB)
    - Magisk > Superuser: allow "Shell" when the box asks (needed to read partitions)
  Run (PowerShell):  .\sk3-day1.ps1 -Box 192.168.1.50      (or -Box usb for a cable)
  Space needed on the PC: about 12 GB.
#>
param(
  [string]$Box = "usb",
  [string]$Out = "$env:USERPROFILE\NeonTV\sk3-backup-$(Get-Date -Format yyyyMMdd-HHmm)",
  [switch]$ReportOnly
)
$ErrorActionPreference = "Stop"

$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = (Get-ChildItem "$env:USERPROFILE\platform-tools" -Filter adb.exe -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1).FullName }
if (-not $adb) { throw "adb.exe not found. Put platform-tools in $env:USERPROFILE\platform-tools" }

$target = @()
if ($Box -ne "usb") {
  if ($Box -notmatch ":") { $Box = "${Box}:5555" }
  & $adb connect $Box | Out-Host
  $target = @("-s", $Box)
}
function Sh([string]$cmd) { (& $adb @target shell $cmd 2>&1) -join "`n" }
function Su([string]$cmd) { (& $adb @target shell "su -c '$cmd'" 2>&1) -join "`n" }

$model = Sh "getprop ro.product.model"
Write-Host "Box: $model" -ForegroundColor Cyan
if ((Su "id") -notmatch "uid=0") {
  # Ugoos ships a userdebug build (ro.debuggable=1), so adbd itself can run as root too
  Write-Host "Magisk did not give Shell root, trying 'adb root'..." -ForegroundColor Yellow
  & $adb @target root | Out-Host
  Start-Sleep 3
  if ($Box -ne "usb") { & $adb connect $Box | Out-Null }
  function Su([string]$cmd) { (& $adb @target shell $cmd 2>&1) -join "`n" }
  if ((Su "id") -notmatch "uid=0") { throw "No root for shell. Open Magisk > Superuser and allow Shell, then run again." }
}

New-Item -ItemType Directory -Force -Path $Out | Out-Null
$report = Join-Path $Out "baseline.txt"
function Section([string]$title, [string]$text) { Add-Content $report "`n===== $title =====`n$text" }

Write-Host "Writing baseline report..." -ForegroundColor Cyan
Section "getprop" (Sh "getprop")
Section "kernel cmdline" (Su "cat /proc/cmdline")
Section "SELinux" (Sh "getenforce")
Section "uname" (Sh "uname -a")
Section "slots" (Sh "getprop ro.boot.slot_suffix")
Section "partitions" (Su "ls -l /dev/block/by-name/")
Section "mounts" (Sh "cat /proc/mounts")
Section "display" (Sh "dumpsys display | grep -E 'mBaseDisplayInfo|supportedModes|mActiveMode|HdrCapabilities|mUserPreferredMode' | head -40")
Section "wm" (Sh "wm size; wm density; dumpsys window displays | grep -iE 'init=|base=|cur=|app=' | head -6")
Section "UI width cap" (Sh "cmd overlay lookup android android:integer/config_maxUiWidth 2>/dev/null; getprop persist.sys.framebuffer")
Section "SurfaceFlinger" (Sh "dumpsys SurfaceFlinger | head -80")
Section "DRM modes" (Su "for f in /sys/class/drm/*/modes; do echo `$f; cat `$f; done")
Section "HDMI status" (Su "for f in /sys/class/drm/*HDMI*/status /sys/class/drm/*HDMI*/edid; do echo `$f; ls -l `$f; done")
Section "media codecs" (Sh "cat /vendor/etc/media_codecs*.xml /odm/etc/media_codecs*.xml 2>/dev/null | grep -E '<MediaCodec |Feature|Limit name=\"size\"'")
Section "codec list" (Sh "dumpsys media.player | head -60")
Section "Ugoos AFR" (Sh "pm list packages -e com.ugoos.afr; dumpsys activity services com.ugoos.afr | head -20; settings list global | grep -iE 'afr|frame_rate|match' ; settings list system | grep -iE 'afr|frame_rate|match'")
Section "Neon decoders" (Sh "cat /sdcard/Android/data/com.neontokyo.os/files/decoders.txt 2>/dev/null || echo 'Neon Tokyo OS not installed yet'")
Section "audio" (Sh "dumpsys audio | grep -iE 'encoding|hdmi|passthrough|surround' | head -60")
Section "Dolby / licences" (Su "ls -la /vendor/etc/dolby* /vendor/lib*/libdovi* /vendor/etc/*dv* 2>/dev/null; getprop | grep -iE 'dolby|dovi|memc|afr|hdr'")
Section "packages" (Sh "pm list packages -f -s; echo ---user; pm list packages -f -3")
Section "home" (Sh "cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME")
Section "services running" (Sh "dumpsys activity services | grep -E 'ServiceRecord' | head -80")
Section "Magisk" (Su "magisk -v; magisk -V; ls /data/adb/modules")
Section "storage" (Sh "df -h")
Section "memory" (Sh "cat /proc/meminfo | head -5")
Section "GPU" (Sh "dumpsys SurfaceFlinger | grep -i GLES")
Section "thermal" (Su "for z in /sys/class/thermal/thermal_zone*; do echo `$(cat `$z/type) `$(cat `$z/temp); done")
Write-Host "Report: $report" -ForegroundColor Green
if ($ReportOnly) { return }

# ---------- partition backup ----------
$skip = @("userdata", "metadata", "cache")
$lines = (Su "ls /dev/block/by-name/") -split "\s+" | Where-Object { $_ -and ($skip -notcontains $_) }
$sumFile = Join-Path $Out "sha256.txt"
$bad = @()
foreach ($p in $lines) {
  $dest = Join-Path $Out "$p.img"
  Write-Host ("{0,-20}" -f $p) -NoNewline
  $boxSum = ((Su "sha256sum /dev/block/by-name/$p") -split "\s+")[0]
  # exec-out keeps the bytes raw (no CR/LF translation)
  $psi = New-Object System.Diagnostics.ProcessStartInfo
  $psi.FileName = $adb
  $psi.Arguments = (($target + @("exec-out", "su -c 'cat /dev/block/by-name/$p'")) | ForEach-Object { if ($_ -match " ") { "`"$_`"" } else { $_ } }) -join " "
  $psi.RedirectStandardOutput = $true
  $psi.UseShellExecute = $false
  $proc = [System.Diagnostics.Process]::Start($psi)
  $fs = [System.IO.File]::Create($dest)
  $proc.StandardOutput.BaseStream.CopyTo($fs)
  $fs.Close(); $proc.WaitForExit()
  $pcSum = (Get-FileHash $dest -Algorithm SHA256).Hash.ToLower()
  $size = (Get-Item $dest).Length
  if ($pcSum -eq $boxSum) { Write-Host ("ok  {0,8:N0} MB" -f ($size / 1MB)) -ForegroundColor Green }
  else { Write-Host "MISMATCH (box $boxSum, pc $pcSum)" -ForegroundColor Red; $bad += $p }
  Add-Content $sumFile "$pcSum  $p.img"
}
if ($bad.Count) { Write-Host "Partitions that did not match: $($bad -join ', '). Run again before going further." -ForegroundColor Red }
else { Write-Host "All partitions saved and verified in $Out" -ForegroundColor Green }
Write-Host "Keep this folder safe (an external disk too): it holds the box's own licence data."
