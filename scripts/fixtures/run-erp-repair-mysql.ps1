param(
    [Parameter(Mandatory)]
    [ValidateSet('asset', 'auth', 'finance', 'hr', 'inventory', 'manufacturing', 'master', 'procurement', 'project', 'sales')]
    [string]$Target,

    [ValidatePattern('^[A-Za-z][A-Za-z0-9_$.]*$')]
    [string[]]$TestClass = @(),

    [switch]$FixedSchema
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$targetName = $Target.ToLowerInvariant()
$schema = if ($FixedSchema) { "omni_$targetName" } else { "erp_fix_$targetName" }
$runKey = [Guid]::NewGuid().ToString('N').Substring(0, 8)
$migrationAccount = "ef_m_${targetName}_${runKey}"
$runtimeAccount = "ef_r_${targetName}_${runKey}"
$migrationPassword = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
$runtimePassword = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
$accountsCreated = $false
$dockerEnv = [ordered]@{
    OMNI_ERP_TEST_TARGET = $targetName
    OMNI_ERP_TEST_SCHEMA = $schema
    OMNI_ERP_TEST_URL = "jdbc:mysql://mysql:3306/${schema}?serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&sslMode=DISABLED"
    OMNI_ERP_TEST_MIGRATION_USER = $migrationAccount
    OMNI_ERP_TEST_MIGRATION_PASSWORD = $migrationPassword
    OMNI_ERP_TEST_USER = $runtimeAccount
    OMNI_ERP_TEST_PASSWORD = $runtimePassword
}
$previousEnvironment = @{}

function Invoke-FixtureSql([string]$Sql) {
    $result = @($Sql | & docker exec -i $mysqlId sh -c 'export MYSQL_PWD=$MYSQL_ROOT_PASSWORD; exec mysql --protocol=socket -uroot --batch --raw --skip-column-names' 2>&1)
    if ($LASTEXITCODE -ne 0) {
        $safeMessage = ($result -join [Environment]::NewLine).Replace($migrationPassword, '***').Replace($runtimePassword, '***')
        throw "ERP 夹具 SQL 失败。$safeMessage"
    }
    $result
}

function Invoke-FixtureTests([string]$Module, [string]$Classes) {
    & docker compose @composeArgs run --rm @envArgs backend ./mvnw -B -pl "omni-$Module" -am "-Dtest=$Classes" '-Dsurefire.failIfNoSpecifiedTests=false' test
    if ($LASTEXITCODE -ne 0) {
        throw "Docker 中的 $Module 测试失败，退出码 $LASTEXITCODE。"
    }
}

Push-Location $root
try {
    $context = & docker context show
    $endpoint = & docker context inspect $context --format '{{.Endpoints.docker.Host}}'
    if ($LASTEXITCODE -ne 0 -or $endpoint -notmatch '^(npipe|unix)://') {
        throw 'ERP 夹具需要本机 Docker。'
    }
    $mysql = @(& docker ps -q --filter 'label=com.docker.compose.project=omni-stack' --filter 'label=com.docker.compose.service=mysql')
    if ($LASTEXITCODE -ne 0 -or $mysql.Count -ne 1) {
        throw 'ERP 夹具需要标准 omni-stack 项目的一个在用 MySQL 容器。'
    }
    $mysqlId = $mysql[0]
    $inspection = & docker inspect --format '{{.State.Health.Status}} {{range $name, $_ := .NetworkSettings.Networks}}{{println $name}}{{end}}' $mysqlId
    if (($inspection -join ' ') -notmatch '^healthy\b' -or ($inspection -join ' ') -notmatch '\bomni-stack_default\b') {
        throw 'MySQL 健康检查或 Compose 网络与标准配置不符。'
    }
    if ($FixedSchema) {
        $mount = & docker inspect --format '{{range .Mounts}}{{if eq .Destination "/var/lib/mysql"}}{{.Type}} {{.Name}}{{end}}{{end}}' $mysqlId
        if ($LASTEXITCODE -ne 0 -or $mount -ne 'volume omni-stack_erp-repair-omni-mysql-data') {
            throw '固定 Schema 夹具必须使用 ERP 修复隔离 MySQL 卷。'
        }
    }
    $null = & docker volume create omni-stack_erp-repair-evidence
    if ($LASTEXITCODE -ne 0) {
        throw '无法准备 Docker 证据卷。'
    }

    $partialRevokes = Invoke-FixtureSql 'SELECT @@partial_revokes;'
    $grantSchema = $schema
    if ($partialRevokes -eq '0') {
        $grantSchema = $schema.Replace('_', '\_')
    }
    $quote = [char]96
    $accountsCreated = $true
    $null = Invoke-FixtureSql @"
CREATE DATABASE IF NOT EXISTS $quote$schema$quote CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER '$migrationAccount'@'%' IDENTIFIED BY '$migrationPassword';
CREATE USER '$runtimeAccount'@'%' IDENTIFIED BY '$runtimePassword';
GRANT ALL PRIVILEGES ON $quote$grantSchema$quote.* TO '$migrationAccount'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON $quote$grantSchema$quote.* TO '$runtimeAccount'@'%';
"@
    $composeArgs = @('-p', 'omni-stack-tools', '-f', 'compose.tools.yaml', '-f', 'docker/tools/compose.erp-repair.yaml')
    $envArgs = foreach ($key in $dockerEnv.Keys) {
        $previousEnvironment[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
        [Environment]::SetEnvironmentVariable($key, $dockerEnv[$key], 'Process')
        '-e'
        $key
    }
    Invoke-FixtureTests 'db-migrator' 'ErpRepairSchemaTest'
    if ($TestClass.Count -gt 0) {
        Invoke-FixtureTests $targetName ($TestClass -join ',')
    }
}
finally {
    try {
        if ($accountsCreated) {
            $null = Invoke-FixtureSql "DROP USER IF EXISTS '$migrationAccount'@'%', '$runtimeAccount'@'%';"
        }
    }
    finally {
        foreach ($key in $previousEnvironment.Keys) {
            [Environment]::SetEnvironmentVariable($key, $previousEnvironment[$key], 'Process')
        }
        Pop-Location
    }
}
