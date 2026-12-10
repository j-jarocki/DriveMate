param(
    [Parameter(Mandatory = $false)]
    [string]$ApiKey,
    [Parameter(Mandatory = $true)]
    [string]$AllowedClientAddress,
    [Parameter(Mandatory = $true)]
    [string]$ServiceAddress
)
$ErrorActionPreference = "Stop"
$BackendDir = Split-Path -Parent $PSScriptRoot
Set-Location $BackendDir
if ([string]::IsNullOrWhiteSpace($ApiKey)) {
    $SecureKey = Read-Host "Enter a strong shared RAG_API_KEY" -AsSecureString
    $Bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($SecureKey)
    try { $ApiKey = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($Bstr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($Bstr) }
}
$ApiKey = $ApiKey.Trim()
if ($ApiKey.Length -lt 32 -or $ApiKey -match '^(SET_|YOUR_|CHANGEME|CHANGE_ME)') { throw "RAG_API_KEY must be a strong random secret of at least 32 characters." }
if ($AllowedClientAddress -notmatch '^[0-9a-fA-F:.]+$') { throw "AllowedClientAddress must be an IP address." }
if ($ServiceAddress -notmatch '^https?://[^\s]+$') { throw "ServiceAddress must be an HTTP(S) URL reachable by the backend host." }

if (-not (Test-Path ".\.venv\Scripts\python.exe")) { py -3.12 -m venv .venv }
$Python = (Resolve-Path ".\.venv\Scripts\python.exe").Path
& $Python -m pip install --upgrade pip
if ($LASTEXITCODE -ne 0) { throw "pip upgrade failed." }
& $Python -m pip install -r requirements-rag.txt
if ($LASTEXITCODE -ne 0) { throw "RAG dependencies installation failed." }

$EnvPath = Join-Path $BackendDir ".env"
$ExistingLines = @()
if (Test-Path $EnvPath) { $ExistingLines = @(Get-Content -Path $EnvPath) }
$NewLines = New-Object 'System.Collections.Generic.List[string]'
$KeyWritten = $false
foreach ($Line in $ExistingLines) {
    if ($Line -match '^\s*RAG_API_KEY\s*=') {
        if (-not $KeyWritten) { $NewLines.Add("RAG_API_KEY=$ApiKey"); $KeyWritten = $true }
    } else { $NewLines.Add([string]$Line) }
}
if (-not $KeyWritten) { $NewLines.Add("RAG_API_KEY=$ApiKey") }
[System.IO.File]::WriteAllLines($EnvPath, $NewLines, (New-Object System.Text.UTF8Encoding -ArgumentList $false))
$env:RAG_API_KEY = $ApiKey
$env:PYTHONPATH = $BackendDir

Write-Host "Building the RAG index from: $BackendDir"
& $Python -m scripts.build_rag_index
if ($LASTEXITCODE -ne 0) { throw "RAG index build failed. Check Python output above." }
$IndexPath = Join-Path $BackendDir "data\rag_index.sqlite3"
if (-not (Test-Path $IndexPath)) { throw "RAG index file is missing: $IndexPath" }

$RuleName = "DriveMate RAG 8100 from trusted backend host"
Get-NetFirewallRule -DisplayName $RuleName -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $RuleName -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8100 -RemoteAddress $AllowedClientAddress -Profile Any | Out-Null
$Listener = Get-NetTCPConnection -State Listen -LocalPort 8100 -ErrorAction SilentlyContinue
if ($Listener) { throw "Port 8100 is already listening. Check the existing process before starting another RAG service." }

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
if (-not $Ready) { Get-Content $Stderr -Tail 40 -ErrorAction SilentlyContinue; throw "RAG service did not become ready. See $Stderr" }
Write-Host "RAG service ready at $ServiceAddress/health"
Write-Host "Firewall access restricted to the supplied trusted backend address."
Write-Host "The shared secret was saved locally and was not printed."
