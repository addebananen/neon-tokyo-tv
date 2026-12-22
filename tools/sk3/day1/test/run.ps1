# Runs the whole box day (sk3-boxdag.ps1 and every script it calls) against the fake adb in this
# folder, then checks what it wrote. CI: .github/workflows/sk3-scripts.yml. Linux or Windows pwsh.
$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$day1 = Split-Path $here
$work = Join-Path ([System.IO.Path]::GetTempPath()) "sk3-boxdag-test"
Remove-Item -Recurse -Force $work -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $work | Out-Null
$env:USERPROFILE = $work
# Forward slashes: on Windows the fake runs in Git's bash
$env:FAKE_ADB_LOG = (Join-Path $work "adb.log") -replace '\\', '/'
$env:FAKE_ADB_SH = (Join-Path $here "adb") -replace '\\', '/'
$env:PATH = "$here$([System.IO.Path]::PathSeparator)$env:PATH"

# A module as GitHub hands it out: an artifact zip holding the module zip
$mod = Join-Path $work "mod"
New-Item -ItemType Directory -Force -Path $mod | Out-Null
Set-Content (Join-Path $mod "module.prop") "id=neon-tokyo-os"
Compress-Archive -Path (Join-Path $mod "*") -DestinationPath (Join-Path $work "neon-tokyo-os-module.zip")
Compress-Archive -Path (Join-Path $work "neon-tokyo-os-module.zip") -DestinationPath (Join-Path $work "neon-tokyo-os-magisk.zip")

# One tiny test file with its manifest, so nothing is downloaded
$files = Join-Path $work "testfiles"
New-Item -ItemType Directory -Force -Path $files | Out-Null
Set-Content (Join-Path $files "manifest.csv") "file,video,fps,hdr,audio,passthrough`nhevc-2160p23.976-hdr10.mkv,hevc,23.976,hdr10,eac3,true"
Set-Content (Join-Path $files "hevc-2160p23.976-hdr10.mkv") "not a film"

& (Join-Path $day1 "sk3-boxdag.ps1") -Box 10.0.0.2 -Module (Join-Path $work "neon-tokyo-os-magisk.zip") -NeonDir (Join-Path $work "NeonTV") -Yes -Quick -Files $files
if ($LASTEXITCODE) { throw "sk3-boxdag.ps1 stopped (exit $LASTEXITCODE)" }

$fail = 0
function Expect([string]$what, [bool]$ok) {
  if ($ok) { Write-Host "OK   $what" -ForegroundColor Green } else { Write-Host "FAIL $what" -ForegroundColor Red; $script:fail++ }
}
$neon = Join-Path $work "NeonTV"
$backup = Get-ChildItem $neon -Directory -Filter "sk3-backup-*" | Select-Object -First 1
Expect "backup folder" ($null -ne $backup)
Expect "baseline report" (Test-Path (Join-Path $backup.FullName "baseline.txt"))
$sums = Get-Content (Join-Path $backup.FullName "sha256.txt")
Expect "4 partitions saved (userdata and metadata left out)" ($sums.Count -eq 4)
Expect "every partition matched its box checksum" (-not (Select-String -Path (Join-Path $work "NeonTV/boxdag-*/logg.txt") -Pattern "MISMATCH" -Quiet))
$run = Get-ChildItem $neon -Directory -Filter "boxdag-*" | Select-Object -First 1
Expect "install report, no FAIL" ((Test-Path (Join-Path $run.FullName "install-report.txt")) -and -not (Select-String -Path (Join-Path $run.FullName "install-report.txt") -Pattern "^FAIL" -Quiet))
Expect "flagship summary" (Test-Path (Join-Path $run.FullName "flaggskepp/summary.txt"))
Expect "flagship verdict in the summary" (Select-String -Path (Join-Path $run.FullName "sammanfattning.txt") -Pattern "PASS, 0 tappade av" -Quiet)
Expect "speed test results" (Test-Path (Join-Path $run.FullName "hastighet/results.csv"))
$speed = @(Import-Csv (Join-Path $run.FullName "hastighet/results.csv"))
Expect "speed test: no measure over budget on the fake box" (-not ($speed | Where-Object Result -eq "FAIL"))
Expect "speed test: start times, Control Center, glass, SurfaceFlinger, memory, heat, CPU and journal read" (@($speed | Where-Object Result -ne "INFO").Count -ge 15)
Expect "speed test: Control Center open time read (180 ms on the fake box)" ($null -ne ($speed | Where-Object { $_.Measure -like "Control Center opens*" -and $_.Value -like "180 ms*" }))
Expect "speed verdict in the summary" (Select-String -Path (Join-Path $run.FullName "sammanfattning.txt") -Pattern "Hastighetsprovet +\d+ av \d+ i budget" -Quiet)
Expect "health journal copied" (Test-Path (Join-Path $run.FullName "hastighet/health/journal.txt"))
$csv = @(Import-Csv (Join-Path $run.FullName "testfiler/results.csv"))
Expect "test file measured and PASS" ($csv.Count -eq 1 -and $csv[0].result -eq "PASS")
Expect "picture settings read" ((Get-Content (Join-Path $run.FullName "bild.txt")) -match "resolution")
Expect "summary written" (Test-Path (Join-Path $run.FullName "sammanfattning.txt"))
Expect "results zip" ($null -ne (Get-ChildItem $neon -Filter "sk3-boxdag-resultat-*.zip"))
$adbLog = Get-Content $env:FAKE_ADB_LOG -Raw
Expect "module pushed and installed" ($adbLog -match "push .*neon-tokyo-os-module.zip" -and $adbLog -match "install-module")
Expect "never wrote to a partition" (-not ($adbLog -match "dd |of=/dev/block|flash"))
Get-Content (Join-Path $run.FullName "sammanfattning.txt") | Write-Host
if ($fail) { throw "$fail check(s) failed" }
Write-Host "Box day script test: all checks passed" -ForegroundColor Green
