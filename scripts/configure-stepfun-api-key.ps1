[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$exampleFile = Join-Path $projectRoot '.env.example'
$localFile = Join-Path $projectRoot '.env.local'
$deployExampleFile = Join-Path $projectRoot 'deploy/.env.example'
$deployLocalFile = Join-Path $projectRoot 'deploy/.env'
$prometheusTokenFile = Join-Path $projectRoot 'deploy/prometheus/metrics-token'

function Set-EnvValue {
    param(
        [System.Collections.Generic.List[string]] $Lines,
        [Parameter(Mandatory)] [string] $Name,
        [Parameter(Mandatory)] [string] $Value
    )

    $prefix = "$Name="
    for ($index = 0; $index -lt $Lines.Count; $index++) {
        if ($Lines[$index].StartsWith($prefix, [StringComparison]::Ordinal)) {
            $Lines[$index] = "$prefix$Value"
            return
        }
    }
    $Lines.Add("$prefix$Value")
}

function Get-EnvValue {
    param(
        [System.Collections.Generic.List[string]] $Lines,
        [Parameter(Mandatory)] [string] $Name
    )

    $prefix = "$Name="
    foreach ($line in $Lines) {
        if ($line.StartsWith($prefix, [StringComparison]::Ordinal)) {
            return $line.Substring($prefix.Length)
        }
    }
    return ''
}

function New-RandomSecret {
    $randomBytes = [byte[]]::new(48)
    $randomNumberGenerator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $randomNumberGenerator.GetBytes($randomBytes)
    }
    finally {
        $randomNumberGenerator.Dispose()
    }
    return [Convert]::ToBase64String($randomBytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

if (-not (Test-Path -LiteralPath $localFile)) {
    if (-not (Test-Path -LiteralPath $exampleFile)) {
        throw "找不到配置模板：$exampleFile"
    }
    Copy-Item -LiteralPath $exampleFile -Destination $localFile
}

Write-Host '智维云 AgentOps - 阶跃星辰 Step Plan 配置' -ForegroundColor Cyan
Write-Host 'API Key 只会写入已被 Git 忽略的 .env.local，不会写入仓库。'
Write-Host '提示：输入或粘贴时屏幕不会显示任何字符，这是安全输入的正常行为；粘贴完成后直接按 Enter。' -ForegroundColor Yellow
$secureKey = Read-Host '请输入 Step Plan API Key' -AsSecureString
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureKey)
try {
    $apiKey = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
}
finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
}

if ([string]::IsNullOrWhiteSpace($apiKey) -or $apiKey.Length -lt 16 -or $apiKey -match '\s') {
    throw 'API Key 格式无效：不能为空、不能包含空白字符，且长度至少为 16。'
}

$lines = [System.Collections.Generic.List[string]]::new()
foreach ($line in [IO.File]::ReadAllLines($localFile)) {
    $lines.Add($line)
}

Set-EnvValue -Lines $lines -Name 'STEPFUN_API_KEY' -Value $apiKey
Set-EnvValue -Lines $lines -Name 'AI_ENABLED' -Value 'true'
Set-EnvValue -Lines $lines -Name 'AI_CHAT_PROVIDER' -Value 'openai'
Set-EnvValue -Lines $lines -Name 'AI_CHAT_BASE_URL' -Value 'https://api.stepfun.com/step_plan/v1'
Set-EnvValue -Lines $lines -Name 'AI_CHAT_MODEL' -Value 'step-3.7-flash'
Set-EnvValue -Lines $lines -Name 'RAG_ENABLED' -Value 'true'
Set-EnvValue -Lines $lines -Name 'AI_EMBEDDING_PROVIDER' -Value 'transformers'
Set-EnvValue -Lines $lines -Name 'AI_VECTORSTORE_PROVIDER' -Value 'milvus'
Set-EnvValue -Lines $lines -Name 'MILVUS_INITIALIZE_SCHEMA' -Value 'true'

$officialModelBase = 'https://huggingface.co/intfloat/multilingual-e5-small/resolve/5697a65b0a002a92fe8c4fc9d495303ffff9c7d2/onnx'
$legacyMirrorBase = 'https://hf-mirror.com/intfloat/multilingual-e5-small/resolve/5697a65b0a002a92fe8c4fc9d495303ffff9c7d2/onnx'
# Spring AI's Java URL loader does not follow the legacy mirror's HTTP 308 response.
foreach ($resource in @('tokenizer.json', 'model.onnx')) {
    $name = if ($resource -eq 'tokenizer.json') { 'AI_EMBEDDING_TOKENIZER_URI' } else { 'AI_EMBEDDING_MODEL_URI' }
    $currentUri = Get-EnvValue -Lines $lines -Name $name
    if ([string]::IsNullOrWhiteSpace($currentUri) -or $currentUri -eq "$legacyMirrorBase/$resource") {
        Set-EnvValue -Lines $lines -Name $name -Value "$officialModelBase/$resource"
    }
}

if ([string]::IsNullOrWhiteSpace((Get-EnvValue -Lines $lines -Name 'JWT_SECRET'))) {
    Set-EnvValue -Lines $lines -Name 'JWT_SECRET' -Value (New-RandomSecret)
}
$metricsToken = Get-EnvValue -Lines $lines -Name 'METRICS_BEARER_TOKEN'
if ([string]::IsNullOrWhiteSpace($metricsToken)) {
    $metricsToken = New-RandomSecret
    Set-EnvValue -Lines $lines -Name 'METRICS_BEARER_TOKEN' -Value $metricsToken
}

[IO.File]::WriteAllLines($localFile, $lines, [Text.UTF8Encoding]::new($false))
[IO.File]::WriteAllText($prometheusTokenFile, $metricsToken, [Text.UTF8Encoding]::new($false))

if (-not (Test-Path -LiteralPath $deployLocalFile)) {
    if (-not (Test-Path -LiteralPath $deployExampleFile)) {
        throw "找不到部署配置模板：$deployExampleFile"
    }
    Copy-Item -LiteralPath $deployExampleFile -Destination $deployLocalFile
}
$deployLines = [System.Collections.Generic.List[string]]::new()
foreach ($line in [IO.File]::ReadAllLines($deployLocalFile)) {
    $deployLines.Add($line)
}
if ([string]::IsNullOrWhiteSpace((Get-EnvValue -Lines $deployLines -Name 'MINIO_ROOT_USER'))) {
    Set-EnvValue -Lines $deployLines -Name 'MINIO_ROOT_USER' -Value 'agentops-minio'
}
if ([string]::IsNullOrWhiteSpace((Get-EnvValue -Lines $deployLines -Name 'MINIO_ROOT_PASSWORD'))) {
    Set-EnvValue -Lines $deployLines -Name 'MINIO_ROOT_PASSWORD' -Value (New-RandomSecret)
}
[IO.File]::WriteAllLines($deployLocalFile, $deployLines, [Text.UTF8Encoding]::new($false))

$apiKey = $null
$metricsToken = $null
Write-Host '配置成功：Step Plan、本地 Embedding 与 Milvus RAG 已启用。' -ForegroundColor Green
Write-Host "本地配置文件：$localFile"
Write-Host "基础设施配置：$deployLocalFile"
Write-Host "监控凭据文件：$prometheusTokenFile"
Write-Host '下一步：双击 scripts/start-agentops-docker.cmd 构建并启动完整应用。'
