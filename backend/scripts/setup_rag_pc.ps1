param(
    [Parameter(Mandatory = $false)]
    [string]$ApiKey
)

$ErrorActionPreference = "Stop"
$BackendDir = Split-Path -Parent $PSScriptRoot
Set-Location $BackendDir

# Ask for the real shared secret interactively when it was not supplied.
# This avoids putting the secret in the PowerShell command history.
if ([string]::IsNullOrWhiteSpace($ApiKey)) {
    $SecureKey = Read-Host "Wklej PRAWDZIWY wspolny RAG_API_KEY (ten sam klucz wpiszesz pozniej na ASUS-ie)" -AsSecureString
    $Bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($SecureKey)
    try {
        $ApiKey = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($Bstr)
    }
    finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($Bstr)
    }
}

$ApiKey = $ApiKey.Trim()
if ($ApiKey.Length -lt 32 -or $ApiKey -match '^(TWOJ_|SET_THE_SAME|YOUR_|CHANGEME|CHANGE_ME)') {
    throw "RAG_API_KEY jest pusty, przykladowy albo za krotki. Uruchom skrypt ponownie i podaj prawdziwy losowy sekret (minimum 32 znaki)."
}

if (-not (Test-Path ".\.venv\Scripts\python.exe")) {
    py -3.12 -m venv .venv
}
$Python = (Resolve-Path ".\.venv\Scripts\python.exe").Path

& $Python -m pip install --upgrade pip
if ($LASTEXITCODE -ne 0) { throw "pip upgrade failed." }
& $Python -m pip install -r requirements-rag.txt
if ($LASTEXITCODE -ne 0) { throw "RAG dependencies installation failed." }

# Write exactly one RAG_API_KEY entry while preserving all other .env settings.
# UTF-8 without BOM is compatible with python-dotenv.
$EnvPath = Join-Path $BackendDir ".env"
$ExistingLines = @()
if (Test-Path $EnvPath) {
    $ExistingLines = @(Get-Content -Path $EnvPath)
}
$NewLines = New-Object 'System.Collections.Generic.List[string]'
$KeyWritten = $false
foreach ($Line in $ExistingLines) {
    if ($Line -match '^\s*RAG_API_KEY\s*=') {
        if (-not $KeyWritten) {
            $NewLines.Add("RAG_API_KEY=$ApiKey")
            $KeyWritten = $true
        }
    }
    else {
        $NewLines.Add([string]$Line)
    }
}
if (-not $KeyWritten) {
    $NewLines.Add("RAG_API_KEY=$ApiKey")
}
[System.IO.File]::WriteAllLines($EnvPath, $NewLines, (New-Object System.Text.UTF8Encoding -ArgumentList $false))

# These variables are required by the index builder and inherited by uvicorn.
$env:RAG_API_KEY = $ApiKey
$env:PYTHONPATH = $BackendDir

Write-Host "Building the RAG index from: $BackendDir"
& $Python -m scripts.build_rag_index
if ($LASTEXITCODE -ne 0) { throw "RAG index build failed. Check Python output above." }

$IndexPath = Join-Path $BackendDir "data\rag_index.sqlite3"
if (-not (Test-Path $IndexPath)) {
    throw "RAG index build returned success but the index file is missing: $IndexPath"
}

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
Write-Host "The shared secret was saved to .env and is not printed."
