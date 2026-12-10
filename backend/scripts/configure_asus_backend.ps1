param(
    [Parameter(Mandatory = $false)]
    [string]$ApiKey,
    [Parameter(Mandatory = $true)]
    [string]$OllamaBaseUrl,
    [Parameter(Mandatory = $true)]
    [string]$RagServiceUrl,
    [Parameter(Mandatory = $true)]
    [string]$AllowedClientAddress,
    [Parameter(Mandatory = $false)]
    [string]$ExistingEnvPath = ""
)

$ErrorActionPreference = "Stop"
$BackendDir = Split-Path -Parent $PSScriptRoot
Set-Location $BackendDir

if ([string]::IsNullOrWhiteSpace($ApiKey)) {
    $SecureKey = Read-Host "Enter the same RAG_API_KEY configured on the RAG host" -AsSecureString
    $Bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($SecureKey)
    try { $ApiKey = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($Bstr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($Bstr) }
}
$ApiKey = $ApiKey.Trim()
if ($ApiKey.Length -lt 32 -or $ApiKey -match '^(SET_|YOUR_|CHANGEME|CHANGE_ME)') {
    throw "RAG_API_KEY must be the same strong secret on both hosts and contain at least 32 characters."
}
foreach ($Address in @($OllamaBaseUrl, $RagServiceUrl)) {
    if ($Address -notmatch '^https?://[^\s]+$') { throw "Invalid service URL: $Address" }
}
if ($AllowedClientAddress -notmatch '^[0-9a-fA-F:.]+$') { throw "AllowedClientAddress must be an IP address." }

$EnvPath = Join-Path $BackendDir ".env"
if (-not (Test-Path $EnvPath)) {
    if ($ExistingEnvPath -and (Test-Path $ExistingEnvPath)) {
        Copy-Item $ExistingEnvPath $EnvPath
        Write-Host "Copied existing backend configuration."
    } else {
        Copy-Item ".env.example" $EnvPath
        Write-Warning "No existing .env was found. Add your Gemini credentials locally if Gemini is required."
    }
}
$ExistingLines = @(Get-Content -Path $EnvPath)
$Values = [ordered]@{
    "AI_PROVIDER" = "auto"
    "OLLAMA_BASE_URL" = $OllamaBaseUrl.TrimEnd("/")
    "OLLAMA_MODEL" = "qwen3:8b"
    "GEMINI_MODEL" = "gemini-3.5-flash"
    "GEMINI_ALT_MODEL" = "gemini-3.8-flash"
    "LLM_AUTO_ORDER" = "gemini,gemini_alt,ollama"
    "RAG_SERVICE_URL" = $RagServiceUrl.TrimEnd("/")
    "RAG_API_KEY" = $ApiKey
}
$NewLines = New-Object 'System.Collections.Generic.List[string]'
foreach ($Line in $ExistingLines) {
    $MatchedName = $null
    foreach ($Name in $Values.Keys) {
        if ($Line -match ("^\s*" + [regex]::Escape($Name) + "\s*=")) { $MatchedName = $Name; break }
    }
    if ($null -eq $MatchedName) { $NewLines.Add([string]$Line) }
}
foreach ($Name in $Values.Keys) { $NewLines.Add("$Name=$($Values[$Name])") }
[System.IO.File]::WriteAllLines($EnvPath, $NewLines, (New-Object System.Text.UTF8Encoding -ArgumentList $false))

$env:RAG_API_KEY = $ApiKey
$env:RAG_SERVICE_URL = $RagServiceUrl.TrimEnd("/")
if (-not (Test-Path ".\.venv\Scripts\python.exe")) { py -3.12 -m venv .venv }
$Python = (Resolve-Path ".\.venv\Scripts\python.exe").Path
& $Python -m pip install --upgrade pip
if ($LASTEXITCODE -ne 0) { throw "pip upgrade failed." }
& $Python -m pip install -r requirements.txt
if ($LASTEXITCODE -ne 0) { throw "Backend dependency installation failed." }

$RuleName = "DriveMate FastAPI 8000 from trusted client"
Get-NetFirewallRule -DisplayName $RuleName -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $RuleName -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8000 -RemoteAddress $AllowedClientAddress -Profile Any | Out-Null
Write-Host "Backend configuration updated. Existing unrelated .env settings were preserved."
Write-Host "Configured Ollama and RAG endpoints from supplied parameters."
Write-Host "Restart the backend service to apply the updated configuration."
