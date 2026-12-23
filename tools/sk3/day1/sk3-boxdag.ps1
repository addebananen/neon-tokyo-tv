<#
  Neon Tokyo OS, boxdagen: den första timmen med Ugoos SK3:an, steg för steg i ett enda fönster.

  Ordningen (varje steg frågar innan det börjar, och du kan stoppa när som helst med Ctrl+C):
    1. Hittar boxen och kollar att den är en SK3 (RK3588) med root för Shell (Magisk frågar dig en gång)
    2. Backup: kopierar boxens alla partitioner till PC:n och kollar varje kopia (sk3-day1.ps1).
       Boxen ändras inte. Tar 10-20 minuter, kräver ca 12 GB.
    3. Installerar Neon Tokyo OS-modulen, startar om och kollar att allt kom upp (sk3-install.ps1)
    4. Flaggskeppsprovet: musik + film + glas på en gång, räknar tappade bildrutor (sk3-flagship.ps1),
       och hastighetsprovet: starttider, glasets bildtider, minne, värme, journalen (sk3-speed.ps1)
    5. Testfilerna: spelar alla testfiler och mäter läge, avkodare, HDR och ljud (sk3-measure.ps1).
       Laddar ner ca 2 GB första gången.
    6. Packar allt i en zip som du laddar upp i tråden, så ställer jag in bilden och glaset efter din TV

  Rör aldrig: kärnan, vendor, licenspartitionerna eller Magisk (uppdatera INTE Magisk på SK3:an).
  Ångra: Magisk > Moduler > Neon Tokyo OS > Ta bort, starta om.
  Kommer boxen aldrig fram till en hemskärm (bilden startar om och om igen): kör från PC:n, med
  boxen på kabeln eller nätverket,  adb wait-for-device shell magisk --remove-modules
  (Magisks egen räddning: tar bort alla moduler och startar om boxen).

  Kör (PowerShell, i mappen där skripten ligger):
    .\sk3-boxdag.ps1 -Box 192.168.1.50
  -Module pekar på modulens zip om den inte ligger i Hämtade filer. -Yes svarar ja på alla frågor.
#>
param(
  [string]$Box = "usb",
  [string]$Module = "",
  [string]$NeonDir = (Join-Path $env:USERPROFILE "NeonTV"),
  [switch]$Yes,
  [switch]$SkipMeasure,
  # For the script test: short flagship rounds, and the test files from this folder
  [switch]$Quick,
  [string]$Files = ""
)
$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$measureScript = Join-Path (Split-Path $here) "testfiles/sk3-measure.ps1"
$stamp = Get-Date -Format yyyyMMdd-HHmm
$run = Join-Path $NeonDir "boxdag-$stamp"
New-Item -ItemType Directory -Force -Path $run | Out-Null
Start-Transcript -Path (Join-Path $run "logg.txt") | Out-Null

function Step([string]$title) { Write-Host "`n==== $title ====" -ForegroundColor Magenta }
function Ask([string]$q) {
  if ($Yes) { return $true }
  $a = Read-Host "$q [J/n]"
  return -not ($a -match "^(n|nej|no)$")
}
$done = [ordered]@{}

try {
  # ---- 1. The box ----
  Step "1. Hittar boxen"
  $adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
  if (-not $adb) { $adb = (Get-ChildItem (Join-Path $env:USERPROFILE "platform-tools") -Filter adb.exe -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1).FullName }
  if (-not $adb) { throw "Hittar inte adb.exe. Lägg platform-tools i $env:USERPROFILE\platform-tools" }
  $target = @()
  if ($Box -ne "usb") {
    if ($Box -notmatch ":") { $Box = "${Box}:5555" }
    & $adb connect $Box | Out-Host
    $target = @("-s", $Box)
  }
  function Sh([string]$c) { (& $adb @target shell $c 2>&1) -join "`n" }
  $model = Sh "getprop ro.product.model"
  $board = (Sh "getprop ro.board.platform") + (Sh "getprop ro.product.board")
  if ($board -notmatch "rk3588|rk30sdk") { throw "Det här är ingen SK3 ('$model', $board). Inget har gjorts." }
  Write-Host "Box: $model ($board)" -ForegroundColor Cyan
  $root = Sh "su -c 'id'"
  if ($root -notmatch "uid=0") {
    Write-Host "Magisk frågar nu på TV:n om Shell får root. Tryck Tillåt (Allow) med fjärrkontrollen." -ForegroundColor Yellow
    for ($i = 0; $i -lt 12 -and $root -notmatch "uid=0"; $i++) { Start-Sleep 5; $root = Sh "su -c 'id'" }
    if ($root -notmatch "uid=0") { throw "Shell fick inte root. Öppna Magisk > Superuser, slå på Shell och kör igen." }
  }
  Write-Host "Root för Shell: ok" -ForegroundColor Green
  $done["Boxen"] = "$model, root ok"

  # ---- 2. Backup ----
  Step "2. Backup av alla partitioner (boxen ändras inte)"
  $backup = Join-Path $NeonDir "sk3-backup-$stamp"
  if (Ask "Ta backup nu? Tar 10-20 minuter och ca 12 GB") {
    & (Join-Path $here "sk3-day1.ps1") -Box $Box -Out $backup
    $sums = Join-Path $backup "sha256.txt"
    if (-not (Test-Path (Join-Path $backup "baseline.txt"))) { throw "Backupen skrev ingen rapport. Kör inte vidare." }
    $done["Backup"] = "$backup ($((Get-Content $sums -ErrorAction SilentlyContinue).Count) partitioner)"
  } else {
    $done["Backup"] = "hoppade över"
  }

  # ---- 3. Install ----
  Step "3. Installera Neon Tokyo OS"
  if (-not $Module) {
    $downloads = Join-Path $env:USERPROFILE "Downloads"
    $found = Get-ChildItem $downloads, $here -Filter "*neon*os*.zip" -File -ErrorAction SilentlyContinue | Sort-Object LastWriteTime | Select-Object -Last 1
    if ($found) { $Module = $found.FullName }
  }
  if (-not $Module) { throw "Hittar ingen modul-zip. Ladda ner neon-tokyo-os-magisk från länken i tråden, eller ange -Module." }
  # GitHub's artifact download is a zip holding the module zip: take the module out of it
  Add-Type -AssemblyName System.IO.Compression.FileSystem
  $zip = [System.IO.Compression.ZipFile]::OpenRead($Module)
  $inner = $zip.Entries | Where-Object { $_.Name -like "*.zip" } | Select-Object -First 1
  $isModule = $zip.Entries | Where-Object { $_.FullName -eq "module.prop" }
  if (-not $isModule -and $inner) {
    $unwrapped = Join-Path $run $inner.Name
    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($inner, $unwrapped, $true)
    $zip.Dispose()
    $Module = $unwrapped
  } else { $zip.Dispose() }
  Write-Host "Modul: $Module" -ForegroundColor Cyan
  if (Ask "Installera modulen och starta om boxen?") {
    $installArgs = @{ Box = $Box; Module = $Module; Backups = $NeonDir }
    if ($done["Backup"] -eq "hoppade över") { $installArgs["NoBackupCheck"] = $true }
    & (Join-Path $here "sk3-install.ps1") @installArgs
    $report = Join-Path (Split-Path $Module) "install-report.txt"
    if ((Test-Path $report) -and ((Split-Path $report) -ne $run)) { Copy-Item $report $run }
    $fails = (Select-String -Path $report -Pattern "^FAIL" -ErrorAction SilentlyContinue).Count
    $done["Installation"] = if ($fails) { "$fails kontroll(er) misslyckades, se install-report.txt" } else { "allt ok" }
  } else { $done["Installation"] = "hoppade över" }

  # ---- 4. Flagship test ----
  Step "4. Flaggskeppsprovet: allt på en gång, noll tappade bildrutor"
  if (Ask "Kör provet? Tar ca 4 minuter, rör inte fjärrkontrollen") {
    $flag = Join-Path $run "flaggskepp"
    if ($Quick) { & (Join-Path $here "sk3-flagship.ps1") -Box $Box -Rounds 1 -Seconds 2 -Out $flag }
    else { & (Join-Path $here "sk3-flagship.ps1") -Box $Box -Out $flag }
    $fr = @(Import-Csv (Join-Path $flag "results.csv") -ErrorAction SilentlyContinue)
    if ($fr.Count) {
      $frames = 0; $dropped = 0; $p99 = 0.0
      foreach ($row in $fr) { $frames += [int]$row.Frames; $dropped += [int]$row.Dropped; $p99 = [Math]::Max($p99, [double]$row.P99ms) }
      $verdict = if ($dropped -eq 0) { "PASS" } else { "TAPPADE BILDRUTOR" }
      $done["Flaggskeppsprovet"] = "$verdict, $dropped tappade av $frames bildrutor ($($fr.Count) rundor, sämsta 99:e percentil $p99 ms)"
    } else { $done["Flaggskeppsprovet"] = "inget resultat, se mappen flaggskepp" }
  } else { $done["Flaggskeppsprovet"] = "hoppade över" }

  # ---- 4b. Speed test ----
  Step "4b. Hastighetsprovet: starttider, glasets bildtider, minne, värme och OS:ets egen journal"
  if (Ask "Kör hastighetsprovet? Tar ca 5 minuter, rör inte fjärrkontrollen") {
    $speed = Join-Path $run "hastighet"
    $speedArgs = @{ Box = $Box; Out = $speed }
    if ($Quick) { $speedArgs["Quick"] = $true; $speedArgs["Seconds"] = 2 }
    & (Join-Path $here "sk3-speed.ps1") @speedArgs
    $sr = @(Import-Csv (Join-Path $speed "results.csv") -ErrorAction SilentlyContinue)
    if ($sr.Count) {
      $over = @($sr | Where-Object Result -eq "FAIL")
      $inBudget = @($sr | Where-Object Result -eq "PASS").Count
      $done["Hastighetsprovet"] = "$inBudget av $(@($sr | Where-Object Result -ne 'INFO').Count) i budget" + $(if ($over.Count) { ", över: " + (($over | ForEach-Object { "$($_.Measure) $($_.Value)" }) -join "; ") } else { "" })
    } else { $done["Hastighetsprovet"] = "inget resultat, se mappen hastighet" }
  } else { $done["Hastighetsprovet"] = "hoppade över" }

  # ---- 5. Test files ----
  Step "5. Testfilerna: bildlägen, avkodare, HDR och ljud"
  if ($SkipMeasure) { $done["Testfiler"] = "hoppade över" }
  elseif (Ask "Öppna filmappen på TV:n och välj en profil först. Kör testfilerna nu?") {
    $m = Join-Path $run "testfiler"
    $measureArgs = @{ Box = $Box; Out = $m }
    if ($Files) { $measureArgs["Files"] = $Files }
    if ($Quick) { $measureArgs["Seconds"] = 1 }
    & $measureScript @measureArgs
    $csv = Import-Csv (Join-Path $m "results.csv") -ErrorAction SilentlyContinue
    $done["Testfiler"] = "$(@($csv | Where-Object result -eq 'PASS').Count) av $(@($csv).Count) PASS"
  } else { $done["Testfiler"] = "hoppade över" }

  # ---- 6. Results ----
  Step "6. Packar resultaten"
  $baseline = Join-Path $backup "baseline.txt"
  if (Test-Path $baseline) { Copy-Item $baseline $run }
  # The picture settings the box has now, for the best-picture preset (read only)
  Set-Content (Join-Path $run "bild.txt") (Sh "getprop | grep -iE 'persist.vendor.(resolution|display|dovi|vivid|hwc)|persist.sys.(memc|svep|afr|sf.color)|hdmi|hdr'")
  $summary = ($done.GetEnumerator() | ForEach-Object { "{0,-18} {1}" -f $_.Key, $_.Value }) -join "`n"
  Set-Content (Join-Path $run "sammanfattning.txt") $summary -Encoding UTF8
  Write-Host "`n$summary" -ForegroundColor Green
}
catch {
  Write-Host "`nStoppade: $($_.Exception.Message)" -ForegroundColor Red
  $done["Stopp"] = $_.Exception.Message
  Set-Content (Join-Path $run "sammanfattning.txt") (($done.GetEnumerator() | ForEach-Object { "{0,-18} {1}" -f $_.Key, $_.Value }) -join "`n") -Encoding UTF8
  $failed = $true
}
finally {
  Stop-Transcript | Out-Null
  # Partition images stay out of the zip: they hold the box's own licence data and are huge
  $zipPath = Join-Path $NeonDir "sk3-boxdag-resultat-$stamp.zip"
  Compress-Archive -Path (Join-Path $run "*") -DestinationPath $zipPath -Force
  Write-Host "`nLadda upp den här filen i tråden: $zipPath" -ForegroundColor Cyan
}
if ($failed) { exit 1 }
