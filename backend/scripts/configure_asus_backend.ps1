param(
    [Parameter(Mandatory = $true)]
    [ValidateNotNullOrEmpty()]
    [string]$ApiKey,
    [string]$ExistingEnvPath = "C:\Projects\DriveMate\backend\.env"
)

$ErrorActionPreference = "Stop"
$BackendDir = Split-Path -Parent $PSScriptRoot
Set-Location $BackendDir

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
        Write-Warning "Existing .env was not found. Add GEMINI_API_KEY to $EnvPath if you use Gemini."
    }
}

$Lines = @(Get-Content $EnvPath)
function Set-EnvValue([string]$Name, [string]$Value) {
    $script:Found = $false
    $script:Lines = @($script:Lines | ForEach-Object {
        if ($_ -match ("^" + [regex]::Escape($Name) + "=")) {
            $script:Found = $true
            "$Name=$Value"
        } else { $_ }
    })
    if (-not $script:Found) { $script:Lines += "$Name=$Value" }
}
Set-EnvValue "AI_PROVIDER" "auto"
Set-EnvValue "OLLAMA_BASE_URL" "http://100.85.88.100:11434"
Set-EnvValue "OLLAMA_MODEL" "qwen3:8b"
Set-EnvValue "LLM_AUTO_ORDER" "gemini,ollama"
Set-EnvValue "RAG_SERVICE_URL" "http://100.85.88.100:8100"
Set-EnvValue "RAG_API_KEY" $ApiKey
Set-Content -Path $EnvPath -Value $Lines -Encoding UTF8

py -3.12 -m venv .venv
& ".\.venv\Scripts\python.exe" -m pip install --upgrade pip
if ($LASTEXITCODE -ne 0) { throw "pip upgrade failed." }
& ".\.venv\Scripts\python.exe" -m pip install -r requirements.txt
if ($LASTEXITCODE -ne 0) { throw "Backend dependency installation failed." }

$RuleName = "DriveMate FastAPI 8000 from Samsung A56 Tailscale"
Get-NetFirewallRule -DisplayName $RuleName -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $RuleName -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8000 -RemoteAddress "100.66.35.23" -Profile Any | Out-Null

Write-Host "ASUS backend configured."
Write-Host "Backend URL for Samsung A56: http://100.99.64.40:8000"
Write-Host "RAG is remote-only: http://100.85.88.100:8100"
Write-Host "Stop the old port-8000 server, then start with:"
Write-Host ".\.venv\Scripts\python.exe -m uvicorn app.main:app --host 0.0.0.0 --port 8000"
