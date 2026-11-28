$ErrorActionPreference='Stop'
$hubEvidence='C:/tmp/gym-hub-offline-refresh/Validation Evidence/2026-11-28-hub-offline-completeness'
$hubState=[ordered]@{baseSha='c872d978bd1504869ee1802b82b242af5f4cb9d2';startedAt=[DateTime]::UtcNow.ToString('o');status='running';gates=@()}
function Invoke-HubGate([string]$Name,[string[]]$GateArgs) {
  $start=[DateTime]::UtcNow
  & npm @GateArgs *> (Join-Path $hubEvidence ($Name+'.txt'))
  $exit=$LASTEXITCODE
  $hubState.gates+= [ordered]@{name=$Name;exitCode=$exit;startedAt=$start.ToString('o');completedAt=[DateTime]::UtcNow.ToString('o')}
  $hubState|ConvertTo-Json -Depth 6|Set-Content -LiteralPath (Join-Path $hubEvidence 'gate-state.json') -Encoding utf8
  Write-Output ([ordered]@{gate=$Name;exitCode=$exit}|ConvertTo-Json -Compress)
  if ($exit -ne 0) {Get-Content -LiteralPath (Join-Path $hubEvidence ($Name+'.txt')) -Tail 25;throw ('Gate failed: '+$Name)}
}
try {
  Invoke-HubGate 'release-write' @('run','release:write')
  Invoke-HubGate 'lint' @('run','lint:ratchet')
  Invoke-HubGate 'no-skips' @('run','test:no-skips')
  Invoke-HubGate 'coverage' @('run','test:coverage:gate')
  Invoke-HubGate 'app' @('run','test:app')
  Invoke-HubGate 'offline' @('run','test:app:offline')
  $env:BROWSER_SMOKE_INSTALL_RECEIPT='C:/tmp/gym-real-sync-runtime-3b4f76bc-fe25-4949-84be-548d8523728b/browser-install.json'
  $receipt=Get-Content -LiteralPath $env:BROWSER_SMOKE_INSTALL_RECEIPT -Raw|ConvertFrom-Json
  $env:CHROME_PATH=$receipt.executable
  $env:CHROME_EXPECTED_VERSION='158.0.8127.36'
  $env:UPGRADE_SMOKE_EVIDENCE_DIR=Join-Path $hubEvidence 'upgrade'
  Invoke-HubGate 'upgrade' @('run','test:e2e:upgrade')
  Invoke-HubGate 'release' @('run','release:check')
  $hubState.status='passed'
} catch {$hubState.status='failed';$hubState.error=$_.Exception.Message;throw}
finally {$hubState.completedAt=[DateTime]::UtcNow.ToString('o');$hubState|ConvertTo-Json -Depth 6|Set-Content -LiteralPath (Join-Path $hubEvidence 'gate-state.json') -Encoding utf8}
