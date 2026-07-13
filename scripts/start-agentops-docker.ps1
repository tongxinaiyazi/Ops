[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$localFile = Join-Path $projectRoot '.env.local'
$deployFile = Join-Path $projectRoot 'deploy/.env'
$composeFile = Join-Path $projectRoot 'deploy/compose.yml'

try {
    $keyLine = if (Test-Path -LiteralPath $localFile) {
        [IO.File]::ReadAllLines($localFile) |
            Where-Object { $_.StartsWith('STEPFUN_API_KEY=', [StringComparison]::Ordinal) } |
            Select-Object -First 1
    }
    $apiKey = if ($keyLine) { $keyLine.Substring('STEPFUN_API_KEY='.Length) } else { '' }
    if ([string]::IsNullOrWhiteSpace($apiKey)) {
        throw '尚未配置 Step Plan API Key。请先双击 scripts/configure-stepfun-api-key.cmd。'
    }
    $apiKey = $null

    if (-not (Test-Path -LiteralPath $deployFile)) {
        throw '找不到 deploy/.env。请重新运行 API Key 配置脚本。'
    }
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        throw '找不到 docker 命令，请先安装并启动 Docker Desktop。'
    }
    & docker info *> $null
    if ($LASTEXITCODE -ne 0) {
        throw 'Docker Engine 不可用，请先启动 Docker Desktop。'
    }

    Write-Host '正在构建并启动智维云 AgentOps。首次下载依赖和模型可能需要几分钟...' -ForegroundColor Cyan
    Push-Location $projectRoot
    try {
        & docker compose -f $composeFile up -d --build --wait --wait-timeout 600
        if ($LASTEXITCODE -ne 0) {
            throw "Docker Compose 启动失败，错误码：$LASTEXITCODE"
        }
        & docker compose -f $composeFile ps
        if ($LASTEXITCODE -ne 0) {
            throw "无法读取容器状态，错误码：$LASTEXITCODE"
        }
    }
    finally {
        Pop-Location
    }

    Write-Host ''
    Write-Host '启动命令已完成，核心容器均已通过健康检查：' -ForegroundColor Green
    Write-Host '  前端：http://localhost:5173'
    Write-Host '  后端：http://localhost:8080/actuator/health'
    Write-Host '之后可直接在 Docker Desktop 的 Containers 页面启动或停止 agentops 分组。'
}
catch {
    $apiKey = $null
    Write-Host ''
    Write-Host "启动失败：$($_.Exception.Message)" -ForegroundColor Red
    exit 1
}
