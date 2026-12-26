<#
  Neon Tokyo OS "hastighetsprovet": how fast and how steady the OS is on the SK3, in numbers.

  With the Neon Tokyo OS app on the box it measures:
    1. that the OS app is compiled ahead of time (the module does it a minute after each boot;
       if it hasn't after 3 minutes, this script asks for it, as the module would)
    2. start times (am start -W): Home after the app was killed, Home from another app, the film
       app and YouTube the first time and again
    3. the glass on Home with the Deep Blue film playing: NeonGlass's own frame times (draw +
       swap, log NeonGlassPerf), how evenly SurfaceFlinger put the film on the screen, and
       whether the glass had to draw the relit film smaller to keep up
    4. memory (the app's PSS, the box's available memory) and the chip's temperature
    5. the OS app's CPU while another app is in front (should be about nothing)
    6. the OS's own health journal (crashes, freezes, memory squeezes), copied to the PC
  Touches nothing of the box's system: it presses keys, opens the OS's screens, reads counters
  and (with root) stops the OS app once, as Android does when memory runs short.
  Writes summary.txt, results.csv and the raw files; PASS when every number is in the budget.
  Run (PowerShell):  .\sk3-speed.ps1 -Box 192.168.1.50
#>
param([string]$Box = "usb", [int]$Seconds = 60, [switch]$Quick,
      [string]$Out = (Join-Path $env:USERPROFILE "NeonTV\speed-$(Get-Date -Format yyyyMMdd-HHmm)"))
$ErrorActionPreference = "Stop"
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = (Get-ChildItem "$env:USERPROFILE\platform-tools" -Filter adb.exe -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1).FullName }
if (-not $adb) { throw "adb.exe not found" }
$target = @()
if ($Box -ne "usb") { if ($Box -notmatch ":") { $Box = "${Box}:5555" }; & $adb connect $Box | Out-Null; $target = @("-s", $Box) }
function Sh([string]$c) { (& $adb @target shell $c 2>&1) -join "`n" }
function Key([string[]]$k) { foreach ($x in $k) { Sh "input keyevent $x" | Out-Null; Start-Sleep -Milliseconds 450 } }
function Nap([int]$s) { if ($Quick) { Start-Sleep -Milliseconds 100 } else { Start-Sleep $s } }

$pkg = "com.neontokyo.os"
$homeAct = "$pkg/com.lumera.app.launcher.NeonHomeActivity"
$filmsAct = "$pkg/com.lumera.app.MainActivity"
$ytAct = "$pkg/com.lumera.app.youtube.YouTubeActivity"
if ((Sh "pm path $pkg") -notmatch "package:") { throw "Neon Tokyo OS is not installed" }
New-Item -ItemType Directory -Force -Path $Out | Out-Null
$script:rows = @()
function Row([string]$what, [string]$value, [string]$budget, $ok) {
  $res = "INFO"
  if ($ok -eq $true) { $res = "PASS" } elseif ($ok -eq $false) { $res = "FAIL" }
  $script:rows += [pscustomobject]@{ Measure = $what; Value = $value; Budget = $budget; Result = $res }
  $color = "Gray"
  if ($res -eq "PASS") { $color = "Green" } elseif ($res -eq "FAIL") { $color = "Red" }
  $b = ""
  if ($budget) { $b = " (budget $budget)" }
  Write-Host ("{0,-4} {1}: {2}{3}" -f $res, $what, $value, $b) -ForegroundColor $color
}
function Num([string]$text, [string]$pattern) {
  $m = [regex]::Match($text, $pattern)
  if ($m.Success) { return [double]$m.Groups[1].Value }
  return -1
}
$display = Sh "dumpsys display | grep -m1 mActiveMode"
Write-Host "Display: $display" -ForegroundColor Cyan
Set-Content (Join-Path $Out "display.txt") $display

# ---- 1. Compiled ahead of time ----
$filter = ""
$tries = 36
if ($Quick) { $tries = 1 }
for ($i = 0; $i -lt $tries; $i++) {
  $filter = [regex]::Match((Sh "dumpsys package $pkg | grep -m 1 'status='"), "status=([a-z-]+)").Groups[1].Value
  if ($filter -eq "speed" -or $filter -eq "everything") { break }
  if ($i -eq 0) { Write-Host "Waiting for the module to compile the OS app (up to 3 min; it is '$filter' now)..." -ForegroundColor Yellow }
  Start-Sleep 5
}
$compiledBy = "the module"
if ($filter -ne "speed" -and $filter -ne "everything") {
  Write-Host "Compiling it now (as the module does, 1-3 minutes)..." -ForegroundColor Yellow
  Set-Content (Join-Path $Out "compile.txt") (Sh "cmd package compile -m speed -f $pkg")
  $filter = [regex]::Match((Sh "dumpsys package $pkg | grep -m 1 'status='"), "status=([a-z-]+)").Groups[1].Value
  $compiledBy = "this script (the module had not)"
}
Row "OS app compiled" "$filter, by $compiledBy" "speed" ($filter -eq "speed" -or $filter -eq "everything")

# ---- 2. Start times ----
function StartTime([string]$intent, [string]$name) {
  $r = Sh "am start -W $intent"
  Add-Content (Join-Path $Out "starts.txt") "== $name`n$r"
  $ms = Num $r "TotalTime: (\d+)"
  $state = [regex]::Match($r, "LaunchState: (\w+)").Groups[1].Value
  return @($ms, $state)
}
$homeIntent = "-a android.intent.action.MAIN -c android.intent.category.HOME -n $homeAct"
Sh "am start -W -n $homeAct" | Out-Null
Nap 6
# Home after the process went (as after a crash, or Android taking its memory): another app in
# front, the app stopped, then Home
Sh "am start -W -a android.settings.SETTINGS" | Out-Null
Nap 2
$appPid = (Sh "pidof $pkg").Trim().Split(" ")[0]
$killed = $false
if ($appPid -match "^\d+$") { Sh "su -c 'kill $appPid'" | Out-Null; $killed = $true }
Nap 2
$t = StartTime $homeIntent "home-after-kill"
if ($killed) { Row "Home after the app was stopped" "$($t[0]) ms ($($t[1]))" "1500 ms" ($t[0] -ge 0 -and $t[0] -le 1500) }
Nap 12
Sh "am start -W -a android.settings.SETTINGS" | Out-Null
Nap 3
$t = StartTime $homeIntent "home-from-app"
Row "Home from another app" "$($t[0]) ms ($($t[1]))" "300 ms" ($t[0] -ge 0 -and $t[0] -le 300)
Nap 4
$t = StartTime "-n $filmsAct" "films-first"
Row "Film app, first time" "$($t[0]) ms ($($t[1]))" "1000 ms" ($t[0] -ge 0 -and $t[0] -le 1000)
Nap 8
Sh "am start -W $homeIntent" | Out-Null
Nap 3
$t = StartTime "-n $filmsAct" "films-again"
Row "Film app, again" "$($t[0]) ms ($($t[1]))" "400 ms" ($t[0] -ge 0 -and $t[0] -le 400)
Nap 4
$t = StartTime "-n $ytAct" "youtube-first"
Row "YouTube, first time" "$($t[0]) ms ($($t[1]))" "1000 ms" ($t[0] -ge 0 -and $t[0] -le 1000)
Nap 6
Sh "am start -W $homeIntent" | Out-Null
Nap 3
$t = StartTime "-n $ytAct" "youtube-again"
Row "YouTube, again" "$($t[0]) ms ($($t[1]))" "400 ms" ($t[0] -ge 0 -and $t[0] -le 400)

# The Control Center over Home: from the remote's ask to its first frame (log ControlCenter
# "drawn", in uptime seconds; the ask goes the way the Siri Remote's button does)
Sh "am start -W $homeIntent" | Out-Null
Nap 4
$cc = @()
for ($i = 0; $i -lt 3; $i++) {
  Sh "logcat -c" | Out-Null
  $t0 = Num (Sh "cat /proc/uptime; am broadcast -a com.neontokyo.tv.OVERLAY --es show control:main -p $pkg > /dev/null") "^(\d+\.\d+)"
  Nap 3
  $drawn = [regex]::Match((Sh "logcat -d -v uptime -s ControlCenter:I"), "(?m)^\D*?(\d+\.\d+)\]?\s.*ControlCenter: drawn Main")
  if ($t0 -gt 0 -and $drawn.Success) { $cc += [int](([double]$drawn.Groups[1].Value - $t0) * 1000) }
  Sh "am broadcast -a com.neontokyo.tv.OVERLAY --es show off -p $pkg" | Out-Null
  Nap 2
}
if ($cc.Count) {
  $ccMid = ($cc | Sort-Object)[[int][Math]::Floor($cc.Count / 2)]
  Row "Control Center opens (ask to first frame, middle of $($cc.Count))" "$ccMid ms ($($cc -join ', '))" "300 ms" ($ccMid -le 300)
} else { Row "Control Center opens" "no 'drawn' in the log" "" $null }

# ---- 3. The glass on Home ----
Sh "am start -W $homeIntent" | Out-Null
Nap 5
Sh "logcat -c" | Out-Null
$sf = @()
# (Home's SurfaceView: on Android 12 the BLAST child layer holds the film's buffers)
$layers = @((Sh "dumpsys SurfaceFlinger --list") -split "`n" | Where-Object { $_ -match "SurfaceView" -and $_ -match "NeonHome" -and $_ -notmatch "Background" })
$layer = $layers | Where-Object { $_ -match "BLAST" } | Select-Object -First 1
if (-not $layer) { $layer = $layers | Select-Object -First 1 }
$samples = [Math]::Max(1, [int]($Seconds / 12))
for ($s = 0; $s -lt $samples; $s++) {
  if ($Quick) { Start-Sleep -Milliseconds 100 } else { Start-Sleep ([Math]::Max(1, [int]($Seconds / $samples))) }
  if ($layer) { $sf += (Sh "dumpsys SurfaceFlinger --latency '$($layer.Trim())'") }
}
$perf = Sh "logcat -d -s NeonGlassPerf:I"
Set-Content (Join-Path $Out "glass-perf.txt") $perf
$frames = 0; $over = 0; $worstP95 = -1; $ms = 0; $relitWindows = 0; $windows = 0
foreach ($m in [regex]::Matches($perf, "(\d+) frames in (\d+) ms at \d+x\d+: p50 \d+ p95 (\d+) max \d+ ms, (\d+) over 16 ms \(relit (true|false)")) {
  $windows++
  $frames += [int]$m.Groups[1].Value
  $ms += [int]$m.Groups[2].Value
  $worstP95 = [Math]::Max($worstP95, [int]$m.Groups[3].Value)
  $over += [int]$m.Groups[4].Value
  if ($m.Groups[5].Value -eq "true") { $relitWindows++ }
}
if ($windows -gt 0) {
  $fps = [Math]::Round($frames * 1000.0 / [Math]::Max(1, $ms), 1)
  $overPct = [Math]::Round($over * 100.0 / [Math]::Max(1, $frames), 1)
  Row "Glass frames per second (film 60)" "$fps" "55" ($fps -ge 55)
  Row "Glass frame time, worst 95th percentile" "$worstP95 ms ($relitWindows of $windows windows relit)" "16 ms" ($worstP95 -le 16)
  Row "Glass frames over 16 ms" "$over of $frames ($overPct %)" "2 %" ($overPct -le 2)
} else {
  Row "Glass frame times" "no NeonGlassPerf lines (glass off, or not Deep Blue?)" "" $null
}
$sizes = [regex]::Matches($perf, "relit film (now drawn|back) at ([0-9.]+)")
if ($sizes.Count -gt 0) {
  $lastSize = $sizes[$sizes.Count - 1]
  $at = [double]$lastSize.Groups[2].Value
  $steps = ([regex]::Matches($perf, "relit film now drawn at")).Count
  Row "Relit film size" "$($lastSize.Groups[2].Value) of the screen now ($steps step(s) down to keep up)" "1.0" ($at -ge 1.0)
}
elseif ($windows -gt 0) { Row "Relit film size" "full screen" "1.0" $true }
# The glass's GL setup (started as Home's onCreate begins) and what of it Home's first frame still
# waited (older builds), or the film waited off the main thread (builds since the speed critic's
# round 10, where Home draws at once with its painting standing in)
$setup = Sh "logcat -d -s NeonGlass:I"
$setupMs = -1; $waitMs = -1; $filmWait = $false
foreach ($m in [regex]::Matches($setup, "NeonGlass running \(set up in (\d+) ms(?:, (Home|the film) waited (\d+) ms)?")) {
  $setupMs = [int]$m.Groups[1].Value
  $waitMs = if ($m.Groups[3].Success) { [int]$m.Groups[3].Value } else { $setupMs }
  $filmWait = $m.Groups[2].Value -eq "the film"
}
if ($setupMs -ge 0) {
  Row "Glass set up" "$setupMs ms" "150 ms" ($setupMs -le 150)
  if ($filmWait) { Row "The film waited for the glass (Home did not)" "$waitMs ms" "150 ms" ($waitMs -le 150) }
  else { Row "Home's first frame waited for the glass" "$waitMs ms" "50 ms" ($waitMs -le 50) }
}
else { Row "Glass set up" "no 'NeonGlass running' line in the log (it may have rolled over)" "" $null }
Set-Content (Join-Path $Out "surfaceflinger-latency.txt") (($sf -join "`n----`n"))
if ($layer -and $sf.Count -gt 0) {
  $late = 0; $intervals = 0
  foreach ($block in $sf) {
    $lines = $block -split "`n"
    $period = Num $lines[0] "^(\d+)"
    if ($period -le 0) { continue }
    $prev = 0
    foreach ($l in ($lines | Select-Object -Skip 1)) {
      $cols = $l.Trim() -split "\s+"
      if ($cols.Count -lt 3) { continue }
      $present = [double]$cols[1]
      # (0 and INT64_MAX are frames not presented yet)
      if ($present -le 0 -or $present -ge 9e18) { $prev = 0; continue }
      if ($prev -gt 0) {
        $intervals++
        if (($present - $prev) -gt 1.5 * $period) { $late++ }
      }
      $prev = $present
    }
  }
  if ($intervals -gt 0) {
    $latePct = [Math]::Round($late * 100.0 / $intervals, 1)
    Row "Film on screen, frames shown late (SurfaceFlinger)" "$late of $intervals ($latePct %)" "1 %" ($latePct -le 1)
  } else { Row "Film on screen (SurfaceFlinger)" "no frame times read" "" $null }
} else { Row "Film on screen (SurfaceFlinger)" "Home's film layer not found" "" $null }

# ---- 4. Memory and heat ----
$mem = Sh "dumpsys meminfo $pkg"
Set-Content (Join-Path $Out "meminfo.txt") $mem
$pss = Num $mem "TOTAL PSS:\s+(\d+)"
if ($pss -lt 0) { $pss = Num $mem "(?m)^\s*TOTAL\s+(\d+)" }
if ($pss -ge 0) { Row "OS app memory (PSS)" "$([Math]::Round($pss / 1024)) MB" "" $null }
$avail = Num (Sh "cat /proc/meminfo") "MemAvailable:\s+(\d+)"
if ($avail -ge 0) { Row "Box memory available" "$([Math]::Round($avail / 1024)) MB" "800 MB" ($avail / 1024 -ge 800) }
$temps = (Sh "cat /sys/class/thermal/thermal_zone*/temp") -split "`n" | Where-Object { $_ -match "^\d+$" } | ForEach-Object { [int]$_ }
if ($temps) {
  $hot = ($temps | Measure-Object -Maximum).Maximum
  if ($hot -gt 1000) { $hot = [Math]::Round($hot / 1000.0, 1) }
  Row "Chip temperature, hottest zone" "$hot C" "80 C" ($hot -le 80)
}

# ---- 5. CPU behind another app ----
Sh "am start -W -a android.settings.SETTINGS" | Out-Null
Nap 20
$appPid = (Sh "pidof $pkg").Trim().Split(" ")[0]
if ($appPid -match "^\d+$") {
  function Ticks { $f = (Sh "cat /proc/$appPid/stat") -split " "; if ($f.Count -gt 15) { return [long]$f[13] + [long]$f[14] }; return -1 }
  $a = Ticks
  $secs = 30
  if ($Quick) { $secs = 1 }
  Start-Sleep $secs
  $b = Ticks
  if ($a -ge 0 -and $b -ge 0) {
    $cpu = [Math]::Round(($b - $a) / $secs, 1)
    Row "OS app CPU behind another app" "$cpu % of a core" "2 %" ($cpu -le 2)
  }
}
Sh "am start -W $homeIntent" | Out-Null

# ---- 6. The health journal ----
$health = Join-Path $Out "health"
New-Item -ItemType Directory -Force -Path $health | Out-Null
$journal = Sh "cat /sdcard/Android/data/$pkg/files/health/journal.txt"
if ($journal -match "No such file|Permission denied") { $journal = Sh "su -c 'cat /data/media/0/Android/data/$pkg/files/health/journal.txt'" }
if ($journal -match "No such file|Permission denied") { $journal = "" }
Set-Content (Join-Path $health "journal.txt") $journal
$crashes = ([regex]::Matches($journal, " (CRASH in |EXIT (CRASH|NATIVE_CRASH|ANR|INIT_FAILURE) )")).Count
$stalls = ([regex]::Matches($journal, " STALL ")).Count
$caught = ([regex]::Matches($journal, " CAUGHT in ")).Count
$squeezes = ([regex]::Matches($journal, " (MEMORY |EXIT LOW_MEMORY)")).Count
Row "Crashes and ANRs in the journal (since install)" "$crashes" "0" ($crashes -eq 0)
Row "Freezes over 1.5 s in the journal" "$stalls" "0" ($stalls -eq 0)
Row "Faults the OS lived through, in the journal" "$caught" "0" ($caught -eq 0)
Row "Memory squeezes in the journal" "$squeezes" "" $null

$script:rows | Format-Table -AutoSize | Out-String -Width 200 | Set-Content (Join-Path $Out "summary.txt")
$script:rows | Export-Csv (Join-Path $Out "results.csv") -NoTypeInformation
$fails = @($script:rows | Where-Object Result -eq "FAIL").Count
if ($fails -eq 0) { Write-Host "PASS: fast and steady, details in $Out" -ForegroundColor Green }
else { Write-Host "$fails measure(s) over budget, details in $Out" -ForegroundColor Yellow }
