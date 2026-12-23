<#
  Neon Tokyo OS, install on the Ugoos SK3 in one go, AFTER sk3-day1.ps1 has saved the backup.

  What it does:
    1. checks that the backup from sk3-day1.ps1 exists (it refuses without one, unless -NoBackupCheck)
    2. installs the Neon Tokyo OS Magisk module (the module carries the OS app as a system app)
    3. reboots the box and waits for it
    4. checks that it all came up, and writes install-report.txt beside the module:
       the OS app as a privileged system app, Neon Home on the Home button, Ugoos AFR off,
       the screen size and density, the decoder report, the boot-guard counter, no crash

  Undo: Magisk > Modules > Neon Tokyo OS > Remove, then reboot. The box is stock Ugoos again
  (the module's uninstall turns Ugoos AFR back on). Three boots that never reach the home screen
  switch the module off by themselves. A box that never gets as far as a home screen at all (the
  picture restarting over and over, which a boot counter can't see): from the PC, with the box on
  the cable or the network, run  adb wait-for-device shell magisk --remove-modules  (Magisk's own
  rescue: it removes every module and restarts the box).

  Never touched: kernel, vendor, licence partitions, Magisk itself (do NOT update Magisk on the SK3).

  Before you run it, on the box: USB debugging or network ADB on, and Magisk > Superuser allows
  "Shell" (the box asks the first time; you press Allow yourself).
  Run (PowerShell):  .\sk3-install.ps1 -Box 192.168.1.50 -Module .\neon-tokyo-os-module.zip
#>
param(
  [string]$Box = "usb",
  [Parameter(Mandatory = $true)][string]$Module,
  [string]$Backups = "$env:USERPROFILE\NeonTV",
  [switch]$NoBackupCheck
)
$ErrorActionPreference = "Stop"

$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = (Get-ChildItem "$env:USERPROFILE\platform-tools" -Filter adb.exe -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1).FullName }
if (-not $adb) { throw "adb.exe not found. Put platform-tools in $env:USERPROFILE\platform-tools" }
if (-not (Test-Path $Module)) { throw "No module at $Module" }
$Module = (Resolve-Path $Module).Path

if (-not $NoBackupCheck) {
  $backup = Get-ChildItem $Backups -Directory -Filter "sk3-backup-*" -ErrorAction SilentlyContinue |
    Where-Object { Test-Path (Join-Path $_.FullName "baseline.txt") } | Sort-Object Name | Select-Object -Last 1
  if (-not $backup) { throw "No backup from sk3-day1.ps1 in $Backups. Run that first (or -NoBackupCheck if you know what you do)." }
  Write-Host "Backup found: $($backup.FullName)" -ForegroundColor Green
}

$target = @()
function Connect-Box {
  if ($Box -ne "usb") {
    if ($Box -notmatch ":") { $script:Box = "${Box}:5555" }
    & $adb connect $Box | Out-Null
    $script:target = @("-s", $Box)
  }
}
Connect-Box
function Sh([string]$cmd) { (& $adb @target shell $cmd 2>&1) -join "`n" }
function Su([string]$cmd) { (& $adb @target shell "su -c '$cmd'" 2>&1) -join "`n" }

$model = Sh "getprop ro.product.model"
$board = (Sh "getprop ro.board.platform") + (Sh "getprop ro.product.board")
Write-Host "Box: $model ($board)" -ForegroundColor Cyan
if ($board -notmatch "rk3588|rk30sdk") { throw "This is not an RK3588 box ('$model'). Nothing installed." }
if ((Su "id") -notmatch "uid=0") { throw "No root for Shell. Open Magisk > Superuser, allow Shell, and run again." }
$magisk = Su "magisk -v"
Write-Host "Magisk: $magisk (left as it is)" -ForegroundColor Cyan

# 2. The module
Write-Host "Installing the Neon Tokyo OS module..." -ForegroundColor Cyan
& $adb @target push $Module /data/local/tmp/neon-os-module.zip | Out-Host
$install = Su "magisk --install-module /data/local/tmp/neon-os-module.zip"
Write-Host $install
Sh "rm -f /data/local/tmp/neon-os-module.zip" | Out-Null
if ($install -match "Not installed|abort|! Built for") { throw "The module refused this box. Nothing changed." }

# 3. Reboot and wait for the home screen
Write-Host "Rebooting..." -ForegroundColor Cyan
& $adb @target reboot | Out-Null
Start-Sleep 20
$up = $false
for ($i = 0; $i -lt 60; $i++) {
  Connect-Box
  if ((Sh "getprop sys.boot_completed") -match "1") { $up = $true; break }
  Start-Sleep 5
}
if (-not $up) { throw "The box did not come back within 5 minutes. Leave it: after 3 failed boots the module switches itself off." }
Start-Sleep 20

# 4. Checks
$report = Join-Path (Split-Path $Module) "install-report.txt"
Set-Content $report "Neon Tokyo OS install, $(Get-Date)`nBox: $model`nMagisk: $magisk"
$failed = 0
function Check([string]$what, [bool]$ok, [string]$detail) {
  $mark = if ($ok) { "OK  " } else { "FAIL" }
  if (-not $ok) { $script:failed++ }
  $line = "$mark $what" + $(if ($detail) { ": $detail" } else { "" })
  Write-Host $line -ForegroundColor $(if ($ok) { "Green" } else { "Red" })
  Add-Content $report $line
}
$path = Sh "pm path com.neontokyo.os"
Check "OS app installed" ($path -match "package:") $path
$flags = Sh "dumpsys package com.neontokyo.os | grep -m1 -E 'privateFlags|pkgFlags'"
Check "OS app is a privileged system app" ((Sh "dumpsys package com.neontokyo.os") -match "PRIVILEGED") $flags.Trim()
$homeApp = Sh "cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN | tail -n 1"
Check "Neon Home is on the Home button" ($homeApp -match "com.neontokyo.os") $homeApp.Trim()
$afr = Sh "pm list packages -d com.ugoos.afr"
Check "Ugoos AFR off (Neon owns the HDMI mode)" (($afr -match "com.ugoos.afr") -or -not ((Sh "pm list packages com.ugoos.afr") -match "afr")) $afr.Trim()
$size = Sh "wm size; wm density"
Check "Screen size and density" ($size -match "density") ($size -replace "`n", " ")
$module = Su "ls /data/adb/modules"
Check "Module active" ($module -match "neon") ($module -replace "`n", " ")
$boots = Su "cat /data/adb/neon-os/boots 2>/dev/null"
Check "Boot guard reset (home screen reached)" ($boots.Trim() -eq "0" -or $boots.Trim() -eq "") "boots=$($boots.Trim())"
# The app marks the boot it first showed Home in (the module's boot guard reads the same mark)
$bootId = (Sh "cat /proc/sys/kernel/random/boot_id").Trim()
$homeOk = ""
for ($i = 0; $i -lt 12; $i++) {
  $homeOk = (Su "cat /data/user/0/com.neontokyo.os/files/home-ok 2>/dev/null").Trim()
  if ($bootId -and $homeOk -eq $bootId) { break }
  Start-Sleep 5
}
Check "Neon Home was on the screen this boot" ($bootId -and $homeOk -eq $bootId) ""

# The OS app writes its decoder report at start; open Home once and read it from the log
Sh "logcat -c" | Out-Null
Sh "am start -n com.neontokyo.os/com.lumera.app.launcher.NeonHomeActivity" | Out-Null
# (written 12 s after Home starts, out of the way of its first frames)
$decoders = ""
for ($i = 0; $i -lt 8; $i++) {
  Start-Sleep 5
  $decoders = Sh "logcat -d -s NeonDecoders:* NeonMode:*"
  if ($decoders -match "video/hevc") { break }
}
Check "Decoder report" ($decoders -match "video/hevc") (($decoders -split "`n" | Select-Object -First 3) -join " | ")
Add-Content $report "`n===== decoders =====`n$decoders"
$crash = Sh "logcat -d | grep -A12 'FATAL EXCEPTION' | head -30"
Check "No crash at start" (-not $crash) ""
if ($crash) { Add-Content $report "`n===== crash =====`n$crash" }

Write-Host ""
if ($failed -eq 0) {
  Write-Host "Neon Tokyo OS is installed. Report: $report" -ForegroundColor Green
} else {
  Write-Host "$failed check(s) failed. Report: $report  (undo: Magisk > Modules > Remove, reboot)" -ForegroundColor Yellow
}
