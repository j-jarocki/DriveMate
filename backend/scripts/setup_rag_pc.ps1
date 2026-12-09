param(
    [Parameter(Mandatory = $true)]
    [ValidateNotNullOrEmpty()]
    [string]$ApiKey
)

$ErrorActionPreference = "Stop"
$BackendDir = Split-Path -Parent $PSScriptRoot
Set-Location $BackendDir

if (-not (Test-Path ".\.venv\Scripts\python.exe")) {
    py -3.12 -m venv .venv
}
$Python = (Resolve-Path ".\.venv\Scripts\python.exe").Path

& $Python -m pip install --upgrade pip
if ($LASTEXITCODE -ne 0) { throw "pip upgrade failed." }
& $Python -m pip install -r requirements-rag.txt
if ($LASTEXITCODE -ne 0) { throw "RAG dependencies installation failed." }

$EnvPath = Join-Path $BackendDir ".env"
$Lines = if (Test-Path $EnvPath) { @(Get-Content $EnvPath) } else { @() }
$KeyLine = "RAG_API_KEY=$ApiKey"
$Found = $false
$Lines = @($Lines | ForEach-Object {
    if ($_ -match '^RAG_API_KEY=') { $Found = $true; $KeyLine } else { $_ }
})
if (-not $Found) { $Lines += $KeyLine }
Set-Content -Path $EnvPath -Value $Lines -Encoding UTF8

$env:RAG_API_KEY = $ApiKey
& $Python scripts/build_rag_index.py
if ($LASTEXITCODE -ne 0) { throw "RAG index build failed." }

$RuleName = "DriveMate RAG 8100 from ASUS Tailscale"
Get-NetFirewallRule -DisplayName $RuleName -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $RuleName -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8100 -RemoteAddress "100.99.64.40" -Profile Any | Out-Null

$Listener = Get-NetTCPConnection -State Listen -LocalPort 8100 -ErrorAction SilentlyContinue
if ($Listener) {
    throw "Port 8100 is already listening. Check the existing process before starting another RAG service."
}

$LogDir = Join-Path $BackendDir "logs"
New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
$Stdout = Join-Path $LogDir "rag-service.out.log"
$Stderr = Join-Path $LogDir "rag-service.err.log"
Start-Process -FilePath $Python -ArgumentList @("-m","uvicorn","app.rag_service:app","--host","0.0.0.0","--port","8100") -WorkingDirectory $BackendDir -WindowStyle Hidden -RedirectStandardOutput $Stdout -RedirectStandardError $Stderr

$Ready = $false
for ($i = 0; $i -lt 30; $i++) {
    Start-Sleep -Seconds 1
    try {
        $Health = Invoke-RestMethod -Uri "http://127.0.0.1:8100/health" -TimeoutSec 2
        if ($Health.status -eq "ok" -and $Health.index_ready) { $Ready = $true; break }
    } catch { }
}
if (-not $Ready) {
    Get-Content $Stderr -Tail 40 -ErrorAction SilentlyContinue
    throw "RAG service did not become ready. See $Stderr"
}
Write-Host "DriveMate RAG ready: http://100.85.88.100:8100/health"
Write-Host "Index ready. ASUS 100.99.64.40 is allowed through Windows Firewall."
