param(
    [Parameter(Mandatory = $false)]
    [string]$ApiKey,
    [string]$ExistingEnvPath = "C:\Projects\DriveMate\backend\.env"
)

$ErrorActionPreference = "Stop"
$BackendDir = Split-Path -Parent $PSScriptRoot
Set-Location $BackendDir

# If omitted, request the SAME secret that was entered on the AI desktop.
if ([string]::IsNullOrWhiteSpace($ApiKey)) {
    $SecureKey = Read-Host "Wklej DOKLADNIE TEN SAM RAG_API_KEY, ktory ustawiles na PC AI" -AsSecureString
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
    throw "RAG_API_KEY jest pusty, przykladowy albo za krotki. Musi byc identyczny jak na PC AI i miec minimum 32 znaki."
}

$EnvPath = Join-Path $BackendDir ".env"
if (-not (Test-Path $EnvPath)) {
    $Candidates = @(
        $ExistingEnvPath,
        "C:\Projects\DriveMate-ASUS-upgrade\backend\.env",
        "C:\Projects\DriveMate\backend\.env"
    ) | Select-Object -Unique
    $SourceEnv = $Candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
    if ($SourceEnv) {
        Copy-Item $SourceEnv $EnvPath
        Write-Host "Preserved existing backend configuration from $SourceEnv"
    } else {
        Copy-Item ".env.example" $EnvPath
        Write-Warning "Existing .env was not found. Add GEMINI_API_KEY to $EnvPath before relying on Gemini."
    }
}

# Preserve all existing settings (especially GEMINI_API_KEY) and replace only named keys.
$ExistingLines = @(Get-Content -Path $EnvPath)
$Values = [ordered]@{
    "AI_PROVIDER" = "auto"
    "OLLAMA_BASE_URL" = "http://100.85.88.100:11434"
    "OLLAMA_MODEL" = "qwen3:8b"
    "GEMINI_MODEL" = "gemini-3.5-flash"
    "GEMINI_ALT_MODEL" = "gemini-3.8-flash"
    "LLM_AUTO_ORDER" = "gemini,gemini_alt,ollama"
    "RAG_SERVICE_URL" = "http://100.85.88.100:8100"
    "RAG_API_KEY" = $ApiKey
}
$NewLines = New-Object 'System.Collections.Generic.List[string]'
foreach ($Line in $ExistingLines) {
    $MatchedName = $null
    foreach ($Name in $Values.Keys) {
        if ($Line -match ("^\s*" + [regex]::Escape($Name) + "\s*=")) {
            $MatchedName = $Name
            break
        }
    }
    if ($null -eq $MatchedName) {
        $NewLines.Add([string]$Line)
    }
}
foreach ($Name in $Values.Keys) {
    $NewLines.Add("$Name=$($Values[$Name])")
}
$Utf8NoBom = New-Object System.Text.UTF8Encoding -ArgumentList $false
[System.IO.File]::WriteAllLines($EnvPath, $NewLines, $Utf8NoBom)

# The running backend process and any child process will inherit these values.
$env:RAG_API_KEY = $ApiKey
$env:RAG_SERVICE_URL = "http://100.85.88.100:8100"

if (-not (Test-Path ".\.venv\Scripts\python.exe")) {
    py -3.12 -m venv .venv
}
$Python = (Resolve-Path ".\.venv\Scripts\python.exe").Path
& $Python -m pip install --upgrade pip
if ($LASTEXITCODE -ne 0) { throw "pip upgrade failed." }
& $Python -m pip install -r requirements.txt
if ($LASTEXITCODE -ne 0) { throw "Backend dependency installation failed." }

$RuleName = "DriveMate FastAPI 8000 from Samsung A56 Tailscale"
Get-NetFirewallRule -DisplayName $RuleName -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $RuleName -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8000 -RemoteAddress "100.66.35.23" -Profile Any | Out-Null

Write-Host "ASUS backend configured."
Write-Host "Backend URL for Samsung A56: http://100.99.64.40:8000"
Write-Host "RAG proxy target: http://100.85.88.100:8100"
Write-Host "Gemini order set to gemini-3.5-flash -> gemini-3.8-flash -> qwen3:8b."
Write-Host "Existing GEMINI_API_KEY and other unrelated .env settings were preserved."
Write-Host "Stop the old port-8000 server, then start with:"
Write-Host ".\.venv\Scripts\python.exe -m uvicorn app.main:app --host 0.0.0.0 --port 8000"
