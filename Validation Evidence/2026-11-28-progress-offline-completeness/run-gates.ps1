$ErrorActionPreference='Stop'
$progressEvidence='C:/tmp/gym-progress-offline-completeness/Validation Evidence/2026-11-28-progress-offline-completeness'
$progressState=[ordered]@{baseSha='cc389d42320ecf6bf11949203505cca06ceb08b0';startedAt=[DateTime]::UtcNow.ToString('o');status='running';gates=@()}
function Invoke-ProgressGate([string]$Name,[string[]]$GateArgs) {
  $start=[DateTime]::UtcNow
  & npm @GateArgs *> (Join-Path $progressEvidence ($Name+'.txt'))
  $exit=$LASTEXITCODE
  $progressState.gates+= [ordered]@{name=$Name;exitCode=$exit;startedAt=$start.ToString('o');completedAt=[DateTime]::UtcNow.ToString('o')}
  $progressState|ConvertTo-Json -Depth 6|Set-Content -LiteralPath (Join-Path $progressEvidence 'gate-state.json') -Encoding utf8
  Write-Output ([ordered]@{gate=$Name;exitCode=$exit}|ConvertTo-Json -Compress)
  if ($exit -ne 0) {Get-Content -LiteralPath (Join-Path $progressEvidence ($Name+'.txt')) -Tail 25;throw ('Gate failed: '+$Name)}
}
try {
  Invoke-ProgressGate 'release-write' @('run','release:write')
  Invoke-ProgressGate 'lint' @('run','lint:ratchet')
  Invoke-ProgressGate 'no-skips' @('run','test:no-skips')
  Invoke-ProgressGate 'coverage' @('run','test:coverage:gate')
  Invoke-ProgressGate 'app' @('run','test:app')
  Invoke-ProgressGate 'offline' @('run','test:app:offline')
  $env:BROWSER_SMOKE_INSTALL_RECEIPT='C:/tmp/gym-real-sync-runtime-3b4f76bc-fe25-4949-84be-548d8523728b/browser-install.json'
  $receipt=Get-Content -LiteralPath $env:BROWSER_SMOKE_INSTALL_RECEIPT -Raw|ConvertFrom-Json
  $env:CHROME_PATH=$receipt.executable
  $env:CHROME_EXPECTED_VERSION='158.0.8127.36'
  $env:UPGRADE_SMOKE_EVIDENCE_DIR=Join-Path $progressEvidence 'upgrade'
  Invoke-ProgressGate 'upgrade' @('run','test:e2e:upgrade')
  Invoke-ProgressGate 'release' @('run','release:check')
  $progressState.status='passed'
} catch {$progressState.status='failed';$progressState.error=$_.Exception.Message;throw}
finally {$progressState.completedAt=[DateTime]::UtcNow.ToString('o');$progressState|ConvertTo-Json -Depth 6|Set-Content -LiteralPath (Join-Path $progressEvidence 'gate-state.json') -Encoding utf8}
