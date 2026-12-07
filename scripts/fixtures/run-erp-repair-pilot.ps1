#requires -Version 7.4
[CmdletBinding()]
param(
    [switch]$Linked, [switch]$Browser, [string]$BrowserAreas,
    [switch]$ReceiptQuality, [switch]$ReceiptOrdering, [switch]$IssueRounding, [switch]$StocktakePending, [switch]$StocktakeResolution,
    [switch]$StocktakeResolutionReplayOnly,
    [switch]$ManufacturingQuality, [switch]$ManufacturingCostBaseline, [switch]$ManufacturingOperationCost,
    [switch]$ManufacturingCostCompletion, [switch]$ManufacturingCloseReview, [switch]$ManufacturingCloseExecute, [switch]$AssetStocktake,
    [switch]$InvoiceRematch, [switch]$PurchaseReturns, [switch]$PurchaseReturnCredit, [switch]$OpenSupply, [switch]$PaymentApproval,
    [switch]$PaymentApprovalEvidenceOnly, [switch]$SupplierPayment, [switch]$SupplierPaymentResume, [switch]$BankStatement,
    [switch]$ProjectPayment, [switch]$ProjectPaymentReplayOnly, [switch]$ProjectLabor, [switch]$HrLeaveApproval, [switch]$PayrollInput, [switch]$PayrollPayment, [switch]$OrderProjects, [switch]$TaxReceipt, [switch]$TaxPosting,
    [switch]$TaxPostingEvidenceOnly, [switch]$TaxReconciliation, [switch]$ProjectProfit, [switch]$TradeLedger,
    [switch]$PaidCredit, [switch]$SettlePaidCredit, [switch]$FinancialStatements, [switch]$ClosingRecovery, [switch]$ClosingSnapshot,
    [switch]$ReleaseRehearsal, [switch]$RestorePilotBackup, [switch]$InventoryOpening, [switch]$SubledgerOpening, [switch]$OrderOpening, [switch]$AssetOpening,
    [switch]$OpeningCutover,
    [switch]$SimulatedTax, [switch]$SimulatedBank, [switch]$SimulatedPayroll,
    [ValidatePattern('^[a-z0-9][a-z0-9-]{0,31}$')]
    [string]$ReceiptOrderingWindowKey = 'receipt-ordering',
    [ValidatePattern('\A[a-z0-9][a-z0-9-]{0,79}\z')]
    [string]$ReleaseCandidate,
    [ValidatePattern('^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$')]
    [string]$OrderProjectsReleaseMessage
)

$ErrorActionPreference = 'Stop'
if ($ReceiptOrdering -and !$ReceiptQuality) { throw '乱序复验须指定采购质检场景' }
if ($PSBoundParameters.ContainsKey('ReceiptOrderingWindowKey') -and !$ReceiptOrdering) { throw '独立乱序窗口须指定乱序复验' }
if ($StocktakeResolutionReplayOnly -and !$StocktakeResolution) { throw '盘点处置回执重放须指定盘点处置场景' }
if ($PaymentApprovalEvidenceOnly -and !$PaymentApproval) { throw '只读回执复核须指定付款审批场景' }
if ($TaxPostingEvidenceOnly -and !$TaxPosting) { throw '只读票据核对须指定含税过账场景' }
if ($PaidCredit -and !$PurchaseReturnCredit) { throw '已付款贷项验收须使用采购红字隔离场景' }
if ($SettlePaidCredit -and !$PaidCredit) { throw '贷项结算验收须续接已付款贷项隔离场景' }
if ($SupplierPaymentResume -and !$SupplierPayment) { throw '供应商付款续接须指定付款场景' }
if ($ProjectPaymentReplayOnly -and !$ProjectPayment) { throw '项目付款回执重放须指定项目付款场景' }
if ($OrderProjectsReleaseMessage -and !$OrderProjects) { throw '放行恢复只适用于项目行的隔离试点' }
if ($RestorePilotBackup -and !$ReleaseRehearsal) { throw '备份恢复须指定隔离发布演练' }
if ($ReleaseCandidate -and !$ReleaseRehearsal) { throw '固定发布候选须指定隔离发布演练' }
$compose = @('-p', 'omni-stack', '--profile', 'full')
$tools = @('-p', 'omni-stack-tools', '-f', 'compose.tools.yaml')
$evidence = 'omni-stack_erp-repair-evidence:/evidence'
$private = 'omni-stack_erp-repair-private:/run/erp-repair'
$record = '/evidence/v1.0/WP-R10/S02/2026-09'
$businessStep = if ($IssueRounding) { 'WP-B05/S01' } elseif ($StocktakePending) { 'WP-B05/S02' } elseif ($StocktakeResolution) { 'WP-B05/S03' } elseif ($ReceiptQuality) { 'WP-B03/S01' } elseif ($ManufacturingQuality) { 'WP-B03/S02' } elseif ($ManufacturingCostBaseline) { 'WP-B08/S01' } elseif ($ManufacturingOperationCost) { 'WP-B08/S02' } elseif ($ManufacturingCostCompletion) { 'WP-B08/S03' } elseif ($ManufacturingCloseReview -or $ManufacturingCloseExecute) { 'WP-B08/S04' } elseif ($AssetStocktake) { 'WP-B11/S02' } elseif ($InvoiceRematch) { 'WP-B04/S01' } elseif ($PurchaseReturns) { 'WP-B04/S02' } elseif ($PurchaseReturnCredit) { 'WP-B04/S03' } elseif ($OpenSupply) { 'WP-B11/S03' } elseif ($PaymentApproval) { 'WP-B06/S01' } elseif ($SupplierPayment) { 'WP-B06/S02' } elseif ($ProjectPayment) { 'WP-B06/S03' } elseif ($BankStatement) { 'WP-B07/S02' } elseif ($ProjectProfit) { 'WP-B09/S02' } elseif ($ProjectLabor) { 'WP-B09/S03' } elseif ($HrLeaveApproval) { 'WP-B10/S01' } elseif ($PayrollInput) { 'WP-B10/S02' } elseif ($PayrollPayment) { 'WP-B10/S03' } elseif ($OrderProjects) { 'WP-B09/S01' } elseif ($TaxReceipt) { 'WP-B02/S02' } elseif ($TaxPosting) { 'WP-B02/S03' } elseif ($TaxReconciliation -or $SimulatedTax) { 'WP-B02/S04' } elseif ($SimulatedBank) { 'WP-B07/S02' } elseif ($SimulatedPayroll) { 'WP-B10/S02' } elseif ($TradeLedger) { 'WP-B12/S01' }
$openingWindows = @(@($InventoryOpening, $SubledgerOpening, $OrderOpening, $AssetOpening, $OpeningCutover) | Where-Object { $_ })
if ($openingWindows.Count -gt 0) {
    if ($businessStep -or $openingWindows.Count -gt 1) { throw '每次选择一项期初验收' }
    $businessStep = 'WP-B11/S02'
}
$financeReview = @($FinancialStatements, $ClosingRecovery, $ReleaseRehearsal, $ClosingSnapshot | Where-Object { $_ })
$historicalClose = $FinancialStatements -or $ReleaseRehearsal
if ($financeReview.Count -gt 0) {
    if ($businessStep -or $financeReview.Count -gt 1) { throw '每次选择一个财务复核窗口' }
    $businessStep = if ($ClosingRecovery) { 'WP-B08/S04' } else { 'WP-B12/S03' }
}
if ($businessStep) {
    $selected = @($IssueRounding, $StocktakePending, $StocktakeResolution, $ReceiptQuality, $ManufacturingQuality, $ManufacturingCostBaseline, $ManufacturingOperationCost, $ManufacturingCostCompletion, $ManufacturingCloseReview, $ManufacturingCloseExecute, $AssetStocktake, $InvoiceRematch, $PurchaseReturns, $PurchaseReturnCredit, $OpenSupply, $PaymentApproval, $SupplierPayment, $ProjectPayment, $BankStatement, $ProjectProfit, $ProjectLabor, $HrLeaveApproval, $PayrollInput, $PayrollPayment, $OrderProjects, $TaxReceipt, $TaxPosting, $TaxReconciliation, $SimulatedTax, $SimulatedBank, $SimulatedPayroll, $TradeLedger | Where-Object { $_ })
    if ($Linked -or $Browser -or $selected.Count -gt 1) {
        throw '每个业务验收场景使用各自的证据和数据卷'
    }
    $compose += @('--profile', 'observability')
    $evidence = 'omni-stack_erp-business-evidence:/evidence'
    $private = 'omni-stack_erp-business-private:/run/erp-repair'
    $record = "/evidence/v1.0/$businessStep/business"
    if ($ReceiptOrdering -and $ReceiptOrderingWindowKey -ne 'receipt-ordering') {
        $record += "/$ReceiptOrderingWindowKey"
    }
}
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$tokenPath = "/run/erp-repair/pilots/tokens-$stamp.json"
$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$volumes = [ordered]@{
    mysql = @{ Key = 'OMNI_MYSQL_VOLUME_NAME'; Destination = '/var/lib/mysql'; Name = 'omni-mysql-data' }
    redis = @{ Key = 'OMNI_REDIS_VOLUME_NAME'; Destination = '/data'; Name = 'omni-redis-data' }
    'rocketmq-broker' = @{ Key = 'OMNI_ROCKETMQ_VOLUME_NAME'; Destination = '/home/rocketmq/store'; Name = 'omni-rocketmq-data' }
}
$originalVolumes = [ordered]@{}
$pilotVolumes = [ordered]@{}
foreach ($row in $volumes.GetEnumerator()) {
    $originalVolumes[$row.Key] = "omni-stack_$($row.Value.Name)"
    $pilotVolumes[$row.Key] = "omni-stack_erp-repair-close-$($row.Value.Name)"
}
if ($businessStep -and !$historicalClose) {
    $prefix = 'omni-stack_erp-business-' + $businessStep.ToLowerInvariant().Replace('/', '-')
    if ($ReceiptOrdering) { $prefix += "-$ReceiptOrderingWindowKey" }
    if ($OpeningCutover) { $prefix += '-cutover' }
    elseif ($openingWindows.Count -gt 0) { $prefix += '-opening' }
    if ($ManufacturingOperationCost -or $ManufacturingCostCompletion -or $ManufacturingCloseReview -or $ManufacturingCloseExecute) { $prefix = 'omni-stack_erp-business-wp-b08-s01' }
    if ($ClosingRecovery) { $prefix = 'omni-stack_erp-business-wp-b05-s03' }
    if ($ClosingSnapshot) { $prefix += '-closing-snapshot' }
    if ($ProjectLabor) { $prefix = 'omni-stack_erp-business-wp-b06-s03' }
    if ($BankStatement -or $SimulatedBank) { $prefix = 'omni-stack_erp-business-wp-b06-s02' }
    if ($PayrollInput -or $SimulatedPayroll) { $prefix = 'omni-stack_erp-business-wp-b10-s01' }
    if ($TaxReceipt -or $TaxPosting -or $TaxReconciliation -or $SimulatedTax -or $PurchaseReturnCredit -or $ProjectProfit -or $TradeLedger) { $prefix = 'omni-stack_erp-business-wp-b09-s01' }
    $migrationPhase = if ($ReceiptQuality -or $OpeningCutover) { 'fresh' } else { 'pilot' }
    $pilotVolumes.mysql = "$prefix-$migrationPhase-omni-mysql-data"
    $pilotVolumes.redis = "$prefix-omni-redis-data"
    $pilotVolumes['rocketmq-broker'] = "$prefix-omni-rocketmq-data"
}
$platform = @('nacos', 'xxl-job-admin')
$providers = @('omni-auth', 'omni-base', 'omni-workflow', 'omni-gateway', 'omni-crm', 'omni-srm', 'omni-asset',
    'omni-master', 'omni-manufacturing', 'omni-project')
$consumers = @('omni-finance', 'omni-sales', 'omni-procurement')
$publishers = @('omni-inventory', 'omni-hr')
$apps = $providers + $consumers + $publishers + @('omni-frontend')
$stopOrder = @('omni-frontend') + $publishers + $consumers + $providers + $platform
$sampling = @('OTLP_EXPORT_ENABLED', 'TRACING_SAMPLING_PROBABILITY')
$sqlCommand = 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --protocol=socket --batch --raw --skip-column-names --default-character-set=utf8mb4'

function Require-Docker([string]$Operation) {
    if ($LASTEXITCODE -ne 0) { throw "$Operation 退出 $LASTEXITCODE" }
}

function Restore-Variable([string]$Name, $Value) {
    if ($null -eq $Value) { Remove-Item -LiteralPath "Env:\$Name" -ErrorAction SilentlyContinue }
    else { Set-Item -LiteralPath "Env:\$Name" -Value $Value }
}

function Read-Model {
    $json = docker compose @compose config --format json
    Require-Docker '读取标准 Compose'
    ConvertFrom-Json -InputObject ($json -join [char]10) -AsHashtable
}

function Get-ServiceContainer([string]$Service) {
    $ids = @(docker compose @compose ps -a -q $Service)
    Require-Docker "读取 $Service 容器"
    if ($ids.Count -ne 1) { throw "$Service 的标准容器数量为 $($ids.Count)" }
    $ids[0]
}

function Save-Record([string]$Name, [object[]]$Lines) {
    $store = 'umask 077; mkdir -p "$1" && cat > "$1/$2"'
    ($Lines -join [char]10) | docker compose @tools run --rm -T --entrypoint sh -v $evidence frontend -c $store sh $record $Name | Out-Null
    Require-Docker "保存 $Name"
}

function Inspect-Volumes($Mapping, [switch]$AllowStopped) {
    foreach ($item in $volumes.GetEnumerator()) {
        $id = Get-ServiceContainer $item.Key
        $format = '{{range .Mounts}}{{if eq .Destination "' + $item.Value.Destination + '"}}{{.Name}}{{end}}{{end}}|{{.State.Status}}|{{with index .State "Health"}}{{.Status}}{{end}}'
        $actual = docker inspect --format $format $id
        Require-Docker "读取 $($item.Key) 实际挂载"
        $mount, $state, $health = $actual -split '\|', 3
        $stopped = $AllowStopped -and $state -in @('created', 'exited')
        if ($mount -ne $Mapping[$item.Key] -or (!$stopped -and $health -ne 'healthy')) {
            throw "$($item.Key) 实际挂载或健康状态不符合预期"
        }
        "$($item.Key)|$id|$actual"
    }
}

function Read-Sql([string]$Container, [string]$Sql) {
    $lines = @($Sql | docker exec -i $Container sh -c $sqlCommand)
    Require-Docker 'MySQL 只读检查'
    $lines
}

function Read-ClosedFingerprint([string]$Container) {
    (Read-Sql $Container @'
SELECT COUNT(*), COALESCE(BIT_XOR(CRC32(CONCAT_WS('|',id,tenant_id,ledger_id,period_code,status,
     COALESCE(closing_voucher_id,''),COALESCE(watermark,''),COALESCE(check_result,'')))),0)
FROM omni_finance.fin_closing_batch WHERE status='CLOSED';
'@) -join [char]10
}

function Stop-Apps {
    docker compose @compose stop @stopOrder | Out-Null
    Require-Docker '停止本项目的应用与平台连接'
}

function Start-Services([string[]]$Services, [switch]$Replace) {
    $arguments = @('up', '-d', '--no-deps', '--no-build', '--wait', '--wait-timeout', '240')
    if ($Replace) { $arguments += '--force-recreate' }
    docker compose @compose @arguments @Services | Out-Null
    Require-Docker "标准服务启动 $($Services -join ',')"
}

function Start-Apps([switch]$SameImages, [switch]$Replace, [switch]$WithoutScheduler) {
    $platformServices = if ($WithoutScheduler) { @('nacos') } else { $platform }
    Start-Services @($platformServices)
    if ($SameImages) {
        Start-Services ($providers + $consumers + $publishers) -Replace:$Replace
    } else {
        Start-Services $providers -Replace:$Replace
        Start-Services $consumers -Replace:$Replace
        Start-Services $publishers -Replace:$Replace
    }
    Start-Services @('omni-frontend') -Replace:$Replace
}

function Switch-Infra($Mapping) {
    foreach ($item in $volumes.GetEnumerator()) {
        Set-Item -LiteralPath "Env:\$($item.Value.Key)" -Value $Mapping[$item.Key]
    }
    $resolved = Read-Model
    foreach ($item in $volumes.GetEnumerator()) {
        if ($resolved.volumes[$item.Value.Name].name -ne $Mapping[$item.Key]) {
            throw "$($item.Key) 的 Compose 卷解析与预期不同"
        }
    }
    Start-Services @('mysql', 'redis', 'rocketmq-broker')
    Inspect-Volumes $Mapping
}

function Read-TargetImage([string]$Tag) {
    $id = docker image inspect --format '{{.Id}}' $Tag
    Require-Docker "读取 $Tag 目标镜像"
    $id
}

function Assert-CandidateImage([string]$Service, [string]$Actual, $Candidate) {
    if ($Candidate -and $Actual -cne $Candidate.Images[$Service].Id) {
        throw "$Service 镜像 $Actual 与候选 $ReleaseCandidate 的 $($Candidate.Images[$Service].Id) 不符"
    }
}

function Read-ReleaseCandidate($Model) {
    $path = "/evidence/v1.0/WP-B12/S03/$ReleaseCandidate"
    $read = 'set -eu; cd "$1"; sha256sum images.tsv inputs.sha256; cat images.tsv'
    $manifest = @(docker compose @tools run --rm -T --entrypoint sh -v "$($evidence):ro" frontend -c $read sh $path)
    Require-Docker "读取发布候选 $ReleaseCandidate"
    $services = $apps + @('omni-db-migrator')
    if ($manifest.Count -ne ($services.Count + 2) -or
        $manifest[0] -cnotmatch '\A[0-9a-f]{64}  images\.tsv\z' -or
        $manifest[1] -cnotmatch '\A[0-9a-f]{64}  inputs\.sha256\z') {
        throw "候选 $ReleaseCandidate 的摘要或镜像清单不完整"
    }
    $rows = $manifest[2..($manifest.Count - 1)]
    $candidate = [pscustomobject]@{
        Images = @{}
        Proof = @("candidate=$ReleaseCandidate", "images_sha256=$($manifest[0].Substring(0, 64))",
            "inputs_sha256=$($manifest[1].Substring(0, 64))") + $rows
    }
    foreach ($row in $rows) {
        if ($row -cnotmatch '\A(omni-[a-z0-9-]+)\t(\S+)\t(sha256:[0-9a-f]{64})\z') {
            throw "候选 $ReleaseCandidate 含格式无效的镜像记录"
        }
        $service, $tag, $id = $Matches[1], $Matches[2], $Matches[3]
        if ($service -cnotin $services -or $candidate.Images.ContainsKey($service) -or $tag -cne $Model.services[$service].image) {
            throw "候选 $ReleaseCandidate 中的服务或标准标签不符：$service $tag"
        }
        $candidate.Images[$service] = @{ Tag = $tag; Id = $id }
    }
    foreach ($service in $services) {
        Assert-CandidateImage $service (Read-TargetImage $candidate.Images[$service].Tag) $candidate
    }
    $candidate
}

function Read-Apps($Model, [switch]$RequireCurrent, [string[]]$Services = $apps, $Candidate) {
    foreach ($service in $Services) {
        $id = Get-ServiceContainer $service
        $actual = docker inspect --format '{{.Image}}' $id
        Require-Docker "读取 $service 实际镜像"
        $tag = $Model.services[$service].image
        if ($Candidate -and $tag -cne $Candidate.Images[$service].Tag) { throw "$service 标准标签在演练中改变" }
        $target = Read-TargetImage $tag
        if ($RequireCurrent -and $actual -ne $target) { throw "$service 未运行当前标准镜像" }
        Assert-CandidateImage $service $actual $Candidate
        "$service|$id|$actual|$tag|$target"
    }
}

function Invoke-MigrationStatus([string]$Name, $Candidate) {
    if ($Candidate) {
        Assert-CandidateImage 'omni-db-migrator' (Read-TargetImage $Candidate.Images['omni-db-migrator'].Tag) $Candidate
        $id = docker compose @compose run -d --no-deps --pull never -T -e DB_MIGRATOR_COMMAND=status omni-db-migrator
        Require-Docker '运行候选迁移器的只读状态检查'
        try {
            $exit = [int](docker wait $id)
            Require-Docker '等待候选迁移器状态检查'
            $image = docker inspect --format '{{.Image}}' $id
            Require-Docker '读取只读迁移容器实际镜像'
            $log = @("container=$id", "image=$image") + @(docker logs $id 2>&1)
            Require-Docker '读取候选迁移状态原始记录'
        } finally {
            docker rm -f $id | Out-Null
            Require-Docker '移除本次只读迁移容器'
        }
    } else {
        $log = @(docker compose @compose run --rm --no-deps -T -e DB_MIGRATOR_COMMAND=status omni-db-migrator 2>&1)
        $exit = $LASTEXITCODE
    }
    Save-Record "$Name-$stamp.log" (@("exit=$exit") + $log)
    if ($Candidate) { Assert-CandidateImage 'omni-db-migrator' $image $Candidate }
    if ($exit -ne 0) { throw "$Name 退出 $exit" }
    $pending = @($log | ForEach-Object { if ("$_" -match 'pending=(\d+)') { [int]$Matches[1] } })
    if ($pending.Count -ne 17) { throw "$Name 正式迁移目标数异常" }
    ($pending | Measure-Object -Sum).Sum
}

function Save-MySqlBackup([string]$Mysql, [string]$Name, [string[]]$Selection) {
    $dump = 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; mysqldump -uroot --protocol=socket --single-transaction --no-tablespaces --routines --triggers --events --set-gtid-purged=OFF "$@" && printf "\n-- OMNI_ERP_REPAIR_BACKUP_COMPLETE\n"'
    $store = @'
set -eu
umask 077
mkdir -p "$1"
gzip -c > "$1/$2.partial"
gzip -t "$1/$2.partial"
[ "$(gzip -dc "$1/$2.partial" | tail -n 1)" = "-- OMNI_ERP_REPAIR_BACKUP_COMPLETE" ]
mv "$1/$2.partial" "$1/$2"
sha256sum "$1/$2"
'@
    $save = @('run', '--rm', '-T', '--entrypoint', 'sh', '-v', $private, 'frontend', '-c',
        ($store -replace [string][char]13, ''), 'sh', '/run/erp-repair/backups', $Name)
    $checksum = docker exec $Mysql sh -c $dump sh @Selection | docker compose @tools @save
    Require-Docker '生成 MySQL 备份并校验完整性'
    $checksum
}

function Backup-Original([string]$Mysql) {
    $checksum = Save-MySqlBackup $Mysql "original-before-$stamp.sql.gz" @('--all-databases')
    Save-Record "original-backup-$stamp.txt" @($checksum)
}

function Read-MySqlDataDigest([string]$Mysql, [string[]]$Schemas) {
    $hash = @'
set -euo pipefail
export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
mysqldump -uroot --protocol=socket --single-transaction --no-tablespaces --set-gtid-purged=OFF \
  --no-create-info --skip-comments --skip-triggers --skip-add-locks --skip-disable-keys \
  --skip-extended-insert --complete-insert --order-by-primary --hex-blob --databases "$@" | sha256sum
'@
    $result = docker exec $Mysql bash -c ($hash -replace [string][char]13, '') bash @Schemas
    Require-Docker '核对 MySQL 数据摘要'
    if ($result -notmatch '^[a-f0-9]{64}  -$') { throw '未取得有效的 MySQL 数据摘要' }
    ($result -split ' ')[0]
}

function Restore-PilotDatabase($Targets, $Candidate) {
    $source = Get-ServiceContainer 'mysql'
    $schemaSql = @'
SELECT SCHEMA_NAME FROM information_schema.SCHEMATA
WHERE SCHEMA_NAME NOT IN ('information_schema','mysql','performance_schema','sys')
ORDER BY SCHEMA_NAME;
'@
    $tableSql = @'
SELECT CONCAT(TABLE_SCHEMA,'.',TABLE_NAME) FROM information_schema.TABLES
WHERE TABLE_TYPE='BASE TABLE' AND TABLE_SCHEMA NOT IN ('information_schema','mysql','performance_schema','sys')
ORDER BY TABLE_SCHEMA,TABLE_NAME;
'@
    $schemas = @(Read-Sql $source $schemaSql)
    if ($schemas -notcontains 'omni_finance' -or $schemas -notcontains 'nacos_config' -or $schemas -notcontains 'xxl_job' -or
        @($schemas | Where-Object { $_ -notmatch '^(omni_[a-z0-9_]+|nacos_config|xxl_job)$' }).Count -ne 0) {
        throw '隔离备份源的 Schema 清单异常'
    }
    $existing = @(docker volume ls --format '{{.Name}}')
    Require-Docker '检查恢复目标卷状态'
    if (@($Targets.Values | Where-Object { $existing -contains $_ }).Count -ne 0) { throw '恢复只使用全新的隔离卷' }
    $sourceTables = @(Read-Sql $source $tableSql)
    $closed = Read-ClosedFingerprint $source
    $digest = Read-MySqlDataDigest $source $schemas
    $name = "pilot-release-$stamp.sql.gz"
    $checksum = Save-MySqlBackup $source $name (@('--hex-blob', '--databases') + $schemas)
    if ($checksum -notmatch '^([a-f0-9]{64})  /run/erp-repair/backups/') { throw '未取得隔离备份的可核对摘要' }
    $archiveSha = $Matches[1]
    Save-Record "backup-source-$stamp.tsv" @(
        "mysql=$source", "volume=$($pilotVolumes.mysql)", "schemas=$($schemas -join ',')",
        "tables=$($sourceTables.Count)", "data_sha256=$digest", "closed=$closed", "backup_sha256=$checksum"
    )

    $mounted = @(Switch-Infra $Targets)
    $target = Get-ServiceContainer 'mysql'
    if ($source -eq $target -or @(Read-Sql $target $tableSql).Count -ne 0) { throw '恢复目标必须是新启动的空库' }
    $readBackup = @'
set -eu
printf '%s  %s\n' "$2" "$1" | sha256sum -c - >/dev/null
gzip -dc "$1"
printf "\nSELECT 'OMNI_ERP_RESTORE_COMPLETE';\n"
'@
    $read = @('run', '--rm', '-T', '--entrypoint', 'sh', '-v', "${private}:ro", 'frontend', '-c',
        ($readBackup -replace [string][char]13, ''), 'sh', "/run/erp-repair/backups/$name", $archiveSha)
    $receipt = @(docker compose @tools @read | docker exec -i $target sh -c $sqlCommand)
    Require-Docker '导入隔离恢复数据库'
    if (($receipt -join [char]10) -ne 'OMNI_ERP_RESTORE_COMPLETE') { throw '恢复 SQL 未完整执行' }
    $targetTables = @(Read-Sql $target $tableSql)
    $targetDigest = Read-MySqlDataDigest $target $schemas
    if (($sourceTables -join [char]10) -cne ($targetTables -join [char]10) -or
        ($schemas -join [char]10) -cne (@(Read-Sql $target $schemaSql) -join [char]10) -or
        $targetDigest -cne $digest -or (Read-ClosedFingerprint $target) -cne $closed) {
        throw '恢复后的 Schema、数据摘要或关账凭证与备份源不符'
    }
    Save-Record "backup-restore-$stamp.tsv" (@(
        "mysql=$target", "schemas=$($schemas.Count)", "tables=$($targetTables.Count)",
        "data_sha256=$targetDigest", "closed=$closed", 'logical_restore=passed'
    ) + $mounted)
    if ((Invoke-MigrationStatus 'restored-before-migrate' $Candidate) -ne 0) { throw '恢复后的迁移历史存在缺项' }
    Invoke-FormalMigration 'restored-migrate' $Candidate
    if ((Invoke-MigrationStatus 'restored-after-migrate' $Candidate) -ne 0 -or (Read-ClosedFingerprint $target) -cne $closed) {
        throw '恢复后重放迁移与关账记录不一致'
    }
    $mounted
}

function Invoke-FormalMigration([string]$Name, $Candidate) {
    if ($Candidate) {
        Assert-CandidateImage 'omni-db-migrator' (Read-TargetImage $Candidate.Images['omni-db-migrator'].Tag) $Candidate
    }
    docker compose @compose up -d --no-deps --no-build --force-recreate omni-db-migrator | Out-Null
    Require-Docker '原位运行正式迁移器'
    $id = Get-ServiceContainer 'omni-db-migrator'
    $exit = docker wait $id
    Require-Docker '核对正式迁移退出'
    $image = docker inspect --format '{{.Image}}' $id
    Require-Docker '读取正式迁移容器实际镜像'
    $log = @(docker logs $id 2>&1)
    Require-Docker '读取正式迁移原始记录'
    Save-Record "$Name-$stamp.log" (@("container=$id", "image=$image", "exit=$exit") + $log)
    Assert-CandidateImage 'omni-db-migrator' $image $Candidate
    if ($exit -ne '0' -or !($log -match '种子数据校验完成: manifestVersion=[^,]+, assertions=[1-9][0-9]*, acceptedOverrides=0')) {
        throw "$Name 迁移或种子断言未通过"
    }
}

function Prepare-PilotPeriod {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $tables = Read-Sql $mysql "SELECT COUNT(*) FROM information_schema.tables WHERE TABLE_SCHEMA IN ('omni_auth','omni_finance','nacos_config');"
    if ($tables -eq '0') { Invoke-FormalMigration 'pilot-initialize' }
    if ((Invoke-MigrationStatus 'pilot-before-business') -ne 0) { throw '试点卷存在未执行迁移' }
    $month = @'
INSERT INTO omni_finance.fin_period
  (tenant_id, ledger_id, period_code, start_date, end_date, status, version, deleted, create_by)
SELECT ledger.tenant_id, ledger.id, '2026-09', '2026-09-01', '2026-09-30', 'OPEN', 0, 0, 'erp-r10-fixture'
FROM omni_finance.fin_ledger ledger
WHERE ledger.tenant_id = 1 AND ledger.ledger_code = 'LEDGER-PILOT-01'
  AND NOT EXISTS (
    SELECT 1 FROM omni_finance.fin_period period
    WHERE period.tenant_id = ledger.tenant_id AND period.ledger_id = ledger.id AND period.period_code = '2026-09'
  );
SELECT period.period_code, period.start_date, period.end_date, period.status, period.create_by
FROM omni_finance.fin_period period
JOIN omni_finance.fin_ledger ledger ON ledger.id = period.ledger_id AND ledger.tenant_id = period.tenant_id
WHERE period.tenant_id = 1 AND ledger.ledger_code = 'LEDGER-PILOT-01' AND period.period_code = '2026-09';
'@
    $lines = @($month | docker exec -i $mysql sh -c $sqlCommand)
    Require-Docker '准备独立的已结束月份试点'
    if ($lines.Count -ne 1 -or $lines[0] -notmatch '^2026-09\t2026-09-01\t2026-09-30\t(OPEN|CLOSED)\terp-r10-fixture$') {
        throw '独立试点期间与验收口径不同'
    }
    Save-Record "pilot-period-$stamp.tsv" $lines
}

function Test-PilotWipContract {
    $null = Inspect-Volumes $pilotVolumes
    $probe = @'
set -eu
url="http://omni-manufacturing:8080/api/internal/manufacturing/wip-summary?tenantId=1&period=2026-09&legalEntityCode=LE-PILOT-01&asOfDate=2026-09-30"
anonymous=$(curl -sS --max-time 10 -o /dev/null -w "%{http_code}" -H "X-Tenant-Id: 1" "$url")
printf 'unauthenticated_http=%s\n' "$anonymous"
[ "$anonymous" = 401 ]
reply=$(curl -fsS --max-time 10 -H "X-Tenant-Id: 1" -H "X-Internal-Token: $OMNI_INTERNAL_API_TOKEN" "$url")
printf '%s\n' "$reply"
printf '%s' "$reply" | grep -F '"code":200' >/dev/null
printf '%s' "$reply" | grep -F '"scope":"LEGAL_ENTITY"' >/dev/null
printf '%s' "$reply" | grep -F '"legalEntityCode":"LE-PILOT-01"' >/dev/null
printf '%s' "$reply" | grep -F '"asOfDate":"2026-09-30"' >/dev/null
'@
    $result = @(docker exec (Get-ServiceContainer 'omni-finance') sh -c ($probe -replace [string][char]13, '') 2>&1)
    $exit = $LASTEXITCODE
    Save-Record "pilot-c20-auth-$stamp.log" (@("exit=$exit") + $result)
    if ($exit -ne 0) { throw '真实 C-20 的认证或对账范围未通过' }
    Write-Output 'C-20 实际内部认证通过，无内部凭据返回 401'
}

function Prepare-ManufacturingFixture([switch]$IndependentQuality) {
    $null = Inspect-Volumes $pilotVolumes
    $seed = @'
START TRANSACTION;
INSERT INTO omni_inventory.inv_warehouse
    (tenant_id, warehouse_code, warehouse_name, legal_entity_code, create_by)
SELECT 1, 'WH-FIX-R05-DATED', 'ERP 修复造数仓库', 'LE-PILOT-01', 'erp-r05-fixture'
WHERE NOT EXISTS (
  SELECT 1 FROM omni_inventory.inv_warehouse wh WHERE wh.tenant_id=1 AND wh.warehouse_code='WH-FIX-R05-DATED'
);
INSERT INTO omni_inventory.inv_stock_balance
    (tenant_id, legal_entity_code, warehouse_id, sku_code, available_qty, value, avg_cost)
SELECT wh.tenant_id, wh.legal_entity_code, wh.id, 'SKU-AVG-001', 7, 52.50, 7.50
FROM omni_inventory.inv_warehouse wh
WHERE wh.tenant_id=1 AND wh.warehouse_code='WH-FIX-R05-DATED' AND wh.legal_entity_code='LE-PILOT-01'
  AND NOT EXISTS (
    SELECT 1 FROM omni_inventory.inv_stock_balance b
    WHERE b.tenant_id=wh.tenant_id AND b.warehouse_id=wh.id AND b.sku_code='SKU-AVG-001'
  );
INSERT INTO omni_inventory.inv_batch
    (tenant_id, legal_entity_code, warehouse_id, sku_code, batch_no, quantity, value,
     expiry_date, source_action_id, create_time, create_by)
SELECT wh.tenant_id, wh.legal_entity_code, wh.id, 'SKU-AVG-001', lot.batch_no, lot.quantity,
       lot.quantity*7.50, CURRENT_DATE + INTERVAL lot.expiry_days DAY, lot.batch_no,
       CURRENT_TIMESTAMP - INTERVAL lot.age_minutes MINUTE, 'erp-r05-fixture'
FROM omni_inventory.inv_warehouse wh
CROSS JOIN (
  SELECT 'ERP-FIX-R05-DATED-A' AS batch_no, 3 AS quantity, 30 AS expiry_days, 30 AS age_minutes
  UNION ALL SELECT 'ERP-FIX-R05-DATED-B', 4, 7, 10
) lot
WHERE wh.tenant_id=1 AND wh.warehouse_code='WH-FIX-R05-DATED' AND wh.legal_entity_code='LE-PILOT-01'
  AND NOT EXISTS (
    SELECT 1 FROM omni_inventory.inv_batch b WHERE b.tenant_id=wh.tenant_id AND b.source_action_id=lot.batch_no
  );
INSERT INTO omni_manufacturing.manufacturing_work_order
    (tenant_id, legal_entity_code, work_order_no, source_plan_line_id, product_sku_id, product_sku_code,
     product_sku_name, quantity, due_date, status, confirmed_action_id, create_by)
SELECT 1, 'LE-PILOT-01', 'ERP-FIX-R05-DATED-WO', 90502, sku.id, sku.sku_code,
       sku.sku_name, 2, CURRENT_DATE, 'RELEASED', 'ERP-FIX-R05-DATED-WO', 'erp-r05-fixture'
FROM omni_master.md_sku sku
WHERE sku.tenant_id=1 AND sku.sku_code='SKU-RET-001'
  AND NOT EXISTS (
    SELECT 1 FROM omni_manufacturing.manufacturing_work_order wo
    WHERE wo.tenant_id=1 AND wo.work_order_no='ERP-FIX-R05-DATED-WO'
  );
INSERT INTO omni_manufacturing.manufacturing_issue_plan
    (tenant_id, work_order_id, bom_version_id, component_sku_id, component_sku_code,
     component_sku_name, planned_qty, unit, action_key, create_by)
SELECT 1, wo.id, 90502, sku.id, sku.sku_code, sku.sku_name, 5, sku.base_unit,
       'ERP-FIX-R05-DATED-PLAN', 'erp-r05-fixture'
FROM omni_manufacturing.manufacturing_work_order wo
CROSS JOIN omni_master.md_sku sku
WHERE wo.tenant_id=1 AND wo.work_order_no='ERP-FIX-R05-DATED-WO'
  AND sku.tenant_id=1 AND sku.sku_code='SKU-AVG-001'
  AND NOT EXISTS (
    SELECT 1 FROM omni_manufacturing.manufacturing_issue_plan plan
    WHERE plan.tenant_id=1 AND plan.action_key='ERP-FIX-R05-DATED-PLAN'
  );
COMMIT;
SELECT (SELECT COUNT(*) FROM omni_inventory.inv_batch
        WHERE tenant_id=1 AND create_by='erp-r05-fixture' AND batch_no IN ('ERP-FIX-R05-DATED-A','ERP-FIX-R05-DATED-B')),
       (SELECT COUNT(*) FROM omni_manufacturing.manufacturing_issue_plan
        WHERE tenant_id=1 AND create_by='erp-r05-fixture' AND action_key='ERP-FIX-R05-DATED-PLAN');
'@
    $lines = @($seed | docker exec -i (Get-ServiceContainer 'mysql') sh -c $sqlCommand)
    Require-Docker '准备 R05 独立领退料夹具'
    if ($lines.Count -ne 1 -or $lines[0] -ne "2$([char]9)1") { throw 'R05 夹具未齐备' }
    Save-Record "manufacturing-fixture-$stamp.tsv" $lines
    if ($IndependentQuality) {
        $work = @'
INSERT IGNORE INTO omni_manufacturing.manufacturing_wo_operation
  (tenant_id, work_order_id, operation_no, operation_name, work_center_id)
SELECT wo.tenant_id, wo.id, 10, '试点工序确认', 90
FROM omni_manufacturing.manufacturing_work_order wo
WHERE wo.tenant_id=1 AND wo.work_order_no='ERP-FIX-R05-DATED-WO';
INSERT IGNORE INTO omni_manufacturing.manufacturing_work_center_rate
  (tenant_id, work_center_id, rate_per_hour, effective_from, approved_by, status)
VALUES (1, 90, 15.00, '2026-11-01', 'B03-S02 隔离样本', 'ACTIVE');
SELECT wo.id, op.id, op.status FROM omni_manufacturing.manufacturing_wo_operation op
JOIN omni_manufacturing.manufacturing_work_order wo ON wo.tenant_id=op.tenant_id AND wo.id=op.work_order_id
WHERE wo.tenant_id=1 AND wo.work_order_no='ERP-FIX-R05-DATED-WO' AND op.operation_no=10;
'@
        $prepared = @(Read-Sql (Get-ServiceContainer 'mysql') $work)
        if ($prepared.Count -ne 1) { throw 'B03-S02 工序夹具缺失' }
        Save-Record "manufacturing-operation-$stamp.tsv" $prepared
    }
}

function Prepare-ManufacturingCostBaseline {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $scope = @(Read-Sql $mysql @'
SELECT ledger.legal_entity_code, ledger.ledger_code, ledger.base_currency, period.start_date, period.end_date, period.status
FROM omni_finance.fin_ledger ledger
JOIN omni_finance.fin_period period ON period.tenant_id=ledger.tenant_id AND period.ledger_id=ledger.id
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND period.period_code='2026-11';
'@)
    if ($scope.Count -ne 1 -or $scope[0] -cne "LE-PILOT-01`tLEDGER-PILOT-01`tCNY`t2026-11-01`t2026-11-30`tOPEN") {
        throw '制造隔离期初的法人、账簿或期间不符'
    }
    $opening = @(Read-Sql $mysql @'
START TRANSACTION;
INSERT INTO omni_inventory.inv_stock_balance
    (tenant_id, legal_entity_code, warehouse_id, sku_code, available_qty, value, avg_cost)
SELECT wh.tenant_id, wh.legal_entity_code, wh.id, 'SKU-AVG-001', 10, 100.00, 10.000000
FROM omni_inventory.inv_warehouse wh
WHERE wh.tenant_id=1 AND wh.warehouse_code='WH-PILOT-01' AND wh.legal_entity_code='LE-PILOT-01'
  AND NOT EXISTS (SELECT 1 FROM omni_inventory.inv_stock_balance balance
    WHERE balance.tenant_id=wh.tenant_id AND balance.warehouse_id=wh.id AND balance.sku_code='SKU-AVG-001');
INSERT INTO omni_inventory.inv_stock_movement
    (tenant_id, legal_entity_code, warehouse_id, sku_code, movement_type, quantity, movement_status,
     source_domain, source_action_id, source_document_id, source_line_id, business_date, unit_cost, value)
SELECT wh.tenant_id, wh.legal_entity_code, wh.id, balance.sku_code, 'RECEIPT_AVAILABLE', 10, 'POSTED',
       'OPENING', 'ERP-B08-S01-OPENING:1', 'ERP-B08-S01-OPENING', '1', '2026-11-01 00:00:00', 10.000000, 100.00
FROM omni_inventory.inv_warehouse wh
JOIN omni_inventory.inv_stock_balance balance ON balance.tenant_id=wh.tenant_id AND balance.warehouse_id=wh.id
WHERE wh.tenant_id=1 AND wh.warehouse_code='WH-PILOT-01' AND wh.legal_entity_code='LE-PILOT-01'
  AND balance.sku_code='SKU-AVG-001' AND balance.available_qty=10 AND balance.value=100.00
  AND NOT EXISTS (SELECT 1 FROM omni_inventory.inv_stock_movement movement
    WHERE movement.tenant_id=wh.tenant_id AND movement.warehouse_id=wh.id AND movement.sku_code=balance.sku_code);
COMMIT;
SELECT id, source_action_id, quantity, value FROM omni_inventory.inv_stock_movement
WHERE tenant_id=1 AND source_action_id='ERP-B08-S01-OPENING:1' AND source_domain='OPENING';
'@)
    if ($opening.Count -ne 1 -or $opening[0] -notmatch '^\d+\tERP-B08-S01-OPENING:1\t10\.000000\t100\.00$') {
        throw '制造隔离期初的库存来源不符'
    }
    Save-Record "manufacturing-opening-source-$stamp.tsv" ($scope + $opening)
}

function Prepare-ManufacturingOperationSample {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $baseline = @(Read-Sql $mysql @'
SELECT batch.voucher_id
FROM omni_finance.fin_opening_batch batch
JOIN omni_finance.fin_ledger ledger ON ledger.tenant_id=batch.tenant_id AND ledger.id=batch.ledger_id
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND ledger.legal_entity_code='LE-PILOT-01'
  AND batch.batch_key='ERP-B08-S01-OPENING' AND batch.status='IMPORTED';
'@)
    if ($baseline.Count -ne 1 -or $baseline[0] -notmatch '^\d+$') { throw '制造工序需要已核对的 B08-S01 期初' }
    $source = @(Read-Sql $mysql @'
START TRANSACTION;
INSERT INTO omni_manufacturing.manufacturing_work_center
  (tenant_id, legal_entity_code, work_center_code, work_center_name, capacity_per_day, create_by)
SELECT 1, 'LE-PILOT-01', 'ERP-B08-S02-CENTER', '工序成本隔离工作中心', 480, 'erp-b08-fixture'
WHERE NOT EXISTS (SELECT 1 FROM omni_manufacturing.manufacturing_work_center
  WHERE tenant_id=1 AND legal_entity_code='LE-PILOT-01' AND work_center_code='ERP-B08-S02-CENTER');
INSERT INTO omni_manufacturing.manufacturing_work_order
  (tenant_id, legal_entity_code, work_order_no, source_plan_line_id, product_sku_id, product_sku_code,
   product_sku_name, quantity, due_date, status, confirmed_action_id, create_by)
SELECT 1, 'LE-PILOT-01', 'ERP-B08-S02-WO', 90802, sku.id, sku.sku_code, sku.sku_name,
  3, '2026-11-21', 'RELEASED', 'ERP-B08-S02-WO', 'erp-b08-fixture'
FROM omni_master.md_sku sku
WHERE sku.tenant_id=1 AND sku.sku_code='SKU-RET-001' AND NOT EXISTS (
  SELECT 1 FROM omni_manufacturing.manufacturing_work_order WHERE tenant_id=1 AND work_order_no='ERP-B08-S02-WO');
INSERT INTO omni_manufacturing.manufacturing_issue_plan
  (tenant_id, work_order_id, bom_version_id, component_sku_id, component_sku_code, component_sku_name,
   planned_qty, unit, action_key, create_by)
SELECT wo.tenant_id, wo.id, 90802, sku.id, sku.sku_code, sku.sku_name, 6, sku.base_unit,
  'ERP-B08-S02-PLAN', 'erp-b08-fixture'
FROM omni_manufacturing.manufacturing_work_order wo
JOIN omni_master.md_sku sku ON sku.tenant_id=wo.tenant_id AND sku.sku_code='SKU-AVG-001'
WHERE wo.tenant_id=1 AND wo.work_order_no='ERP-B08-S02-WO' AND NOT EXISTS (
  SELECT 1 FROM omni_manufacturing.manufacturing_issue_plan WHERE tenant_id=1 AND action_key='ERP-B08-S02-PLAN');
INSERT INTO omni_manufacturing.manufacturing_wo_operation
  (tenant_id, work_order_id, operation_no, operation_name, work_center_id, create_by)
SELECT wo.tenant_id, wo.id, 10, '隔离工序', center.id, 'erp-b08-fixture'
FROM omni_manufacturing.manufacturing_work_order wo
JOIN omni_manufacturing.manufacturing_work_center center ON center.tenant_id=wo.tenant_id
  AND center.legal_entity_code=wo.legal_entity_code AND center.work_center_code='ERP-B08-S02-CENTER'
WHERE wo.tenant_id=1 AND wo.work_order_no='ERP-B08-S02-WO' AND NOT EXISTS (
  SELECT 1 FROM omni_manufacturing.manufacturing_wo_operation op
  WHERE op.tenant_id=wo.tenant_id AND op.work_order_id=wo.id AND op.operation_no=10);
COMMIT;
SELECT wo.id, op.id, op.work_center_id FROM omni_manufacturing.manufacturing_work_order wo
JOIN omni_manufacturing.manufacturing_wo_operation op ON op.tenant_id=wo.tenant_id AND op.work_order_id=wo.id
WHERE wo.tenant_id=1 AND wo.work_order_no='ERP-B08-S02-WO' AND wo.legal_entity_code='LE-PILOT-01';
'@)
    if ($source.Count -ne 1 -or $source[0] -notmatch '^\d+\t\d+\t\d+$') { throw '未核实制造隔离工单和工序' }
    Save-Record "manufacturing-operation-source-$stamp.tsv" ($baseline + $source)
}

function Enable-ManufacturingOperationPilotRule {
    $null = Inspect-Volumes $pilotVolumes
    $rule = @(Read-Sql (Get-ServiceContainer 'mysql') @'
UPDATE omni_finance.fin_rule_version version
JOIN omni_finance.fin_manufacturing_operation_rule rule ON rule.rule_version_id=version.id
JOIN omni_finance.fin_ledger ledger ON ledger.tenant_id=version.tenant_id AND ledger.id=version.ledger_id
SET version.status='ACTIVE', version.update_by='erp-b08-isolated-fixture'
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND ledger.legal_entity_code='LE-PILOT-01'
  AND version.rule_code='MFG-OPERATION-COST-v1' AND version.version_no=1 AND version.status='DRAFT'
  AND rule.approval_ref='Q13-PILOT-MFG-COST-v1'
  AND EXISTS (SELECT 1 FROM omni_manufacturing.manufacturing_cost_collection cost
    JOIN omni_manufacturing.manufacturing_work_order wo ON wo.tenant_id=cost.tenant_id AND wo.id=cost.work_order_id
    WHERE wo.tenant_id=1 AND wo.work_order_no='ERP-B08-S02-WO' AND cost.status='POSTING_FAILED'
      AND cost.amount=30.00 AND cost.rate_approval_ref='ERP-B08-S02-RATE');
SELECT status FROM omni_finance.fin_rule_version WHERE tenant_id=1 AND rule_code='MFG-OPERATION-COST-v1' AND version_no=1;
'@)
    if ($rule.Count -ne 1 -or $rule[0] -ne 'ACTIVE') { throw '隔离工序试点规则未按原失败动作启用' }
    Save-Record "manufacturing-operation-rule-$stamp.tsv" @('LEDGER-PILOT-01|MFG-OPERATION-COST-v1|ACTIVE|Q13-PILOT-MFG-COST-v1')
}

function Test-ManufacturingOperationReceipt {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $receiptSql = @'
SELECT voucher.id, voucher.source_action_id, voucher.rule_version, voucher.total_debit,
       JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.eventId')), msg.status
FROM omni_finance.fin_voucher voucher
JOIN omni_finance.sys_mq_message msg ON msg.tenant_id=voucher.tenant_id
  AND msg.binding_name='finance-posting-result-out-0'
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload,'$.voucherId'))=CAST(voucher.id AS CHAR)
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload,'$.sourceActionId'))=voucher.source_action_id
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload,'$.status'))='POSTED'
WHERE voucher.tenant_id=1 AND voucher.source_domain='MANUFACTURING' AND voucher.posting_type='PROD_OPERATION_COST';
'@
    $deadline = [DateTime]::UtcNow.AddSeconds(60)
    do {
        $receipts = @(Read-Sql $mysql $receiptSql)
        if ($receipts.Count -eq 1 -and $receipts[0] -match '^\d+\tOPERATION:\d+\tMFG-OPERATION-COST-v1:v1\t30\.00\t[0-9a-f-]{36}\t1$') {
            Save-Record "manufacturing-operation-c05-$stamp.tsv" $receipts
            return
        }
        Start-Sleep -Seconds 2
    } while ([DateTime]::UtcNow -lt $deadline)
    throw '工序成本需对应唯一凭证和已发布的 C-05 回执'
}

function Invoke-PilotApi($Model, [switch]$Setup, [switch]$ReceiptReleaseOnly, [long]$WindowStart) {
    $null = Inspect-Volumes $pilotVolumes
    $uuid = Read-Sql (Get-ServiceContainer 'mysql') 'SELECT @@server_uuid;'
    if ($uuid -notmatch '^[a-fA-F0-9-]{36}$') { throw '试点 MySQL UUID 无效' }
    $auth = $Model.services['omni-auth'].environment
    $envs = @{
        WP008_FIXTURE_DB_URL = $auth.SPRING_DATASOURCE_URL
        WP008_FIXTURE_DB_USERNAME = $auth.SPRING_DATASOURCE_USERNAME
        WP008_FIXTURE_DB_PASSWORD = $auth.SPRING_DATASOURCE_PASSWORD
        WP008_FIXTURE_REDIS_HOST = 'redis'
        WP008_FIXTURE_REDIS_PASSWORD = $auth.SPRING_DATA_REDIS_PASSWORD
        WP008_FIXTURE_JWK_ENCRYPT_KEY = $auth.JWK_ENCRYPT_KEY
        WP008_FIXTURE_EXPECT_DB_UUID = $uuid
        WP008_FIXTURE_OUTPUT = $tokenPath
        WP008_FIXTURE_IDENTITIES = 'pilot:1:admin:SUPER_ADMIN'
    }
    if ($ManufacturingCostBaseline -or $ManufacturingOperationCost -or $ManufacturingCostCompletion -or $ManufacturingCloseReview -or $ManufacturingCloseExecute) {
        $envs.ERP_MFG_INTERNAL_TOKEN = $Model.services['omni-finance'].environment.OMNI_INTERNAL_API_TOKEN
        if (!$envs.ERP_MFG_INTERNAL_TOKEN) { throw '缺少本机 Finance 内部对账凭据' }
    }
    if ($ManufacturingOperationCost -or $ManufacturingCostCompletion -or $ManufacturingCloseReview -or $ManufacturingCloseExecute -or $SimulatedTax -or $SimulatedBank -or $SimulatedPayroll) {
        $envs.GRAFANA_PILOT_USER = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_PILOT_PASSWORD = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_PASSWORD
    }
    if ($ClosingRecovery) {
        $envs.GRAFANA_PILOT_USER = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_PILOT_PASSWORD = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_PASSWORD
        $envs.WP008_FIXTURE_IDENTITIES += ';limited:1:erp_b05_res_applicant:ERP_STOCKTAKE_APPLICANT:SUPER_ADMIN'
    }
    if ($historicalClose -or $ClosingSnapshot) {
        $envs.GRAFANA_PILOT_USER = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_PILOT_PASSWORD = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_PASSWORD
    }
    if ($FinancialStatements) {
        $reader = Read-Sql (Get-ServiceContainer 'mysql') @'
SELECT u.username FROM omni_auth.sys_user u
JOIN omni_auth.sys_user_role ur ON ur.user_id=u.id
JOIN omni_auth.sys_role r ON r.id=ur.role_id AND r.tenant_id=u.tenant_id AND r.role_code='USER' AND r.status=1
WHERE u.tenant_id=1 AND u.status=1
  AND NOT EXISTS (SELECT 1 FROM omni_auth.sys_user_role assigned
                  JOIN omni_auth.sys_role_permission rp ON rp.role_id=assigned.role_id
                  JOIN omni_auth.sys_permission p ON p.id=rp.permission_id AND p.permission_code='finance:report:read'
                  WHERE assigned.user_id=u.id AND p.status=1)
  AND u.username REGEXP '^[a-zA-Z0-9_.-]+$'
ORDER BY u.id LIMIT 1;
'@
        if ($reader) { $envs.WP008_FIXTURE_IDENTITIES += ";limited:1:$($reader):USER:SUPER_ADMIN" }
    }
    if ($ReceiptQuality -or $ManufacturingQuality -or $ManufacturingCostCompletion -or $InvoiceRematch -or $PurchaseReturns -or $OpenSupply) {
        $grafana = $Model.services['grafana'].environment
        $envs.GRAFANA_QUALITY_USER = $grafana.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_QUALITY_PASSWORD = $grafana.GF_SECURITY_ADMIN_PASSWORD
        if (!$Setup) {
            $envs.WP008_FIXTURE_IDENTITIES += if ($ManufacturingQuality -or $ManufacturingCostCompletion) {
                ';qa:1:erp_b03_mfg_qa:ERP_B03_MFG_QA:SUPER_ADMIN'
            } elseif ($InvoiceRematch) {
                ';qa:1:erp_b04_receipt_qa:ERP_B04_RECEIPT_QA:SUPER_ADMIN'
            } elseif ($PurchaseReturns) {
                ';qa:1:erp_b04_return_qa:ERP_B04_RETURN_QA:SUPER_ADMIN'
            } elseif ($OpenSupply) {
                ';qa:1:erp_b11_mrp_qa:ERP_B11_MRP_QA:SUPER_ADMIN'
            } else {
                ';qa:1:erp_b03_qa:ERP_B03_QA:SUPER_ADMIN'
            }
        }
    }
    if ($OpenSupply) {
        $envs.ERP_MRP_INTERNAL_TOKEN = $Model.services['omni-procurement'].environment.OMNI_INTERNAL_API_TOKEN
        if (!$envs.ERP_MRP_INTERNAL_TOKEN) { throw '本机采购内部令牌未配置' }
    }
    if ($AssetStocktake) {
        $grafana = $Model.services['grafana'].environment
        $envs.GRAFANA_PILOT_USER = $grafana.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_PILOT_PASSWORD = $grafana.GF_SECURITY_ADMIN_PASSWORD
        if (!$Setup) {
            $envs.WP008_FIXTURE_IDENTITIES += ';reader:1:erp_b11_asset_viewer:ERP_B11_ASSET_VIEWER:SUPER_ADMIN'
        }
    }
    if ($InventoryOpening) {
        $envs.GRAFANA_PILOT_USER = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_PILOT_PASSWORD = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_PASSWORD
        $envs.ERP_OPENING_INTERNAL_TOKEN = $Model.services['omni-finance'].environment.OMNI_INTERNAL_API_TOKEN
        if (!$envs.ERP_OPENING_INTERNAL_TOKEN) { throw '缺少库存期初验收的内部查询凭据' }
        if (!$Setup) { $envs.WP008_FIXTURE_IDENTITIES += ';reader:1:erp_b11_opening_reader:USER:SUPER_ADMIN' }
    }
    if ($SubledgerOpening -or $OrderOpening) {
        $envs.ERP_OPENING_CUSTOMER = Read-Sql (Get-ServiceContainer 'mysql') `
            "SELECT id FROM omni_master.md_partner WHERE tenant_id=1 AND partner_code='CUS-PILOT-001' AND status=1;"
        if ($envs.ERP_OPENING_CUSTOMER -notmatch '^[1-9][0-9]*$') { throw '往来期初试点客户无效' }
        if (!$Setup) { $envs.WP008_FIXTURE_IDENTITIES += ';reader:1:erp_b11_opening_reader:USER:SUPER_ADMIN' }
    }
    if ($OrderOpening) {
        $envs.ERP_ORDER_OPENING_SKU = Read-Sql (Get-ServiceContainer 'mysql') `
            "SELECT id FROM omni_master.md_sku WHERE tenant_id=1 AND sku_code='SKU-AVG-001' AND status=1 AND deleted=0;"
        if ($envs.ERP_ORDER_OPENING_SKU -notmatch '^[1-9][0-9]*$') { throw '未结销售隔离 SKU 无效' }
        $envs.ERP_ORDER_OPENING_INTERNAL_TOKEN = $Model.services['omni-sales'].environment.OMNI_INTERNAL_API_TOKEN
        if (!$envs.ERP_ORDER_OPENING_INTERNAL_TOKEN) { throw '未结销售的库存调用凭据未配置' }
        $envs.GRAFANA_PILOT_USER = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_PILOT_PASSWORD = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_PASSWORD
        if (!$Setup) { $envs.WP008_FIXTURE_IDENTITIES += ';qa:1:erp_b11_opening_qa:ERP_B11_OPENING_QA:SUPER_ADMIN' }
    }
    if ($AssetOpening) {
        $envs.ERP_ASSET_OPENING_LEGAL_ID = Read-Sql (Get-ServiceContainer 'mysql') `
            "SELECT id FROM omni_master.md_legal_entity WHERE tenant_id=1 AND entity_code='LE-PILOT-01' AND status=1 AND deleted=0;"
        if ($envs.ERP_ASSET_OPENING_LEGAL_ID -notmatch '^[1-9][0-9]*$') { throw '固定资产开账试点法人无效' }
        $envs.ERP_ASSET_OPENING_INTERNAL_TOKEN = $Model.services['omni-asset'].environment.OMNI_INTERNAL_API_TOKEN
        if (!$envs.ERP_ASSET_OPENING_INTERNAL_TOKEN) { throw '缺少资产期初验收的内部查询凭据' }
        $envs.GRAFANA_PILOT_USER = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_PILOT_PASSWORD = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_PASSWORD
        $envs.WP008_FIXTURE_IDENTITIES += ';reader:1:erp_b11_opening_reader:USER:SUPER_ADMIN'
    }
    if ($OpeningCutover) {
        $mysql = Get-ServiceContainer 'mysql'
        $envs.ERP_CUTOVER_LEGAL_ID = Read-Sql $mysql `
            "SELECT id FROM omni_master.md_legal_entity WHERE tenant_id=1 AND entity_code='LE-PILOT-01' AND status=1 AND deleted=0;"
        $envs.ERP_CUTOVER_SKU = Read-Sql $mysql `
            "SELECT id FROM omni_master.md_sku WHERE tenant_id=1 AND sku_code='SKU-PILOT-001' AND status=1 AND deleted=0;"
        $envs.ERP_CUTOVER_CUSTOMER = Read-Sql $mysql `
            "SELECT id FROM omni_master.md_partner WHERE tenant_id=1 AND partner_code='CUS-PILOT-001' AND status=1 AND deleted=0;"
        if (@($envs.ERP_CUTOVER_LEGAL_ID, $envs.ERP_CUTOVER_SKU, $envs.ERP_CUTOVER_CUSTOMER |
            Where-Object { $_ -notmatch '^[1-9][0-9]*$' }).Count -gt 0) { throw '切换隔离账的主数据无效' }
        $envs.GRAFANA_PILOT_USER = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_PILOT_PASSWORD = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_PASSWORD
        if (!$Setup) { $envs.WP008_FIXTURE_IDENTITIES += ';reader:1:erp_b11_cutover_reader:USER:SUPER_ADMIN' }
    }
    if ($StocktakePending) {
        $grafana = $Model.services['grafana'].environment
        $envs.GRAFANA_PILOT_USER = $grafana.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_PILOT_PASSWORD = $grafana.GF_SECURITY_ADMIN_PASSWORD
        if (!$Setup) {
            $envs.WP008_FIXTURE_IDENTITIES += ';reader:1:erp_b05_inventory_reader:ERP_B05_INVENTORY_READER:SUPER_ADMIN'
        }
    }
    if ($StocktakeResolution) {
        $grafana = $Model.services['grafana'].environment
        $envs.GRAFANA_PILOT_USER = $grafana.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_PILOT_PASSWORD = $grafana.GF_SECURITY_ADMIN_PASSWORD
        if (!$Setup) {
            $envs.WP008_FIXTURE_IDENTITIES += ';applicant:1:erp_b05_res_applicant:ERP_STOCKTAKE_APPLICANT:SUPER_ADMIN;approver:1:erp_b05_res_approver:ERP_STOCKTAKE_APPROVER:SUPER_ADMIN;confirmer:1:erp_b05_res_confirmer:ERP_B05_STOCKTAKE_COUNTER:SUPER_ADMIN'
        }
    }
    if ($PaymentApproval -or $SupplierPayment -or $ProjectPayment -or $PayrollPayment -or $TaxPosting -or $SubledgerOpening) {
        $envs.ERP_PAYMENT_WORKFLOW_TOKEN = $Model.services['omni-workflow'].environment.OMNI_INTERNAL_API_TOKEN
        if (!$envs.ERP_PAYMENT_WORKFLOW_TOKEN) { throw '本机 Workflow 内部令牌未配置' }
        $ledger = Read-Sql (Get-ServiceContainer 'mysql') "SELECT id FROM omni_finance.fin_ledger WHERE tenant_id = 1 AND ledger_code = 'LEDGER-PILOT-01' AND legal_entity_code = 'LE-PILOT-01' AND status = 1 AND deleted = 0;"
        if ($ledger -notmatch '^[1-9][0-9]*$') { throw '固定付款审批的试点账簿无效' }
        $envs.ERP_PAYMENT_PILOT_LEDGER_ID = $ledger
        $grafana = $Model.services['grafana'].environment
        $envs.GRAFANA_QUALITY_USER = $grafana.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_QUALITY_PASSWORD = $grafana.GF_SECURITY_ADMIN_PASSWORD
        if (!$Setup) {
            $envs.WP008_FIXTURE_IDENTITIES += if ($PayrollPayment) {
                ';applicant:1:erp_b10_pay_applicant:ERP_PAYROLL_PAYMENT_APPLICANT:SUPER_ADMIN;approver:1:erp_b10_pay_approver:ERP_PAYMENT_APPROVER:SUPER_ADMIN;outside:1:erp_b10_pay_outside:ERP_PAYROLL_PAYMENT_CASHIER:SUPER_ADMIN;cashier:1:erp_b10_pay_cashier:ERP_PAYROLL_PAYMENT_CASHIER:SUPER_ADMIN,ERP_PAYROLL_PAYMENT_APPLICANT,ERP_PAYMENT_APPROVER'
            } elseif ($SupplierPayment) {
                ';applicant:1:erp_b06_applicant:ERP_PAYMENT_APPLICANT:SUPER_ADMIN;approver:1:erp_b06_approver:ERP_PAYMENT_APPROVER:SUPER_ADMIN;outside:1:erp_b06_outside:ERP_PAYMENT_CASHIER:SUPER_ADMIN;cashier:1:erp_b06_cashier:ERP_PAYMENT_CASHIER:SUPER_ADMIN,ERP_PAYMENT_APPLICANT,ERP_PAYMENT_APPROVER;qa:1:erp_b06_receipt_qa:ERP_B06_RECEIPT_QA:SUPER_ADMIN'
            } elseif ($SubledgerOpening) {
                ';applicant:1:erp_b06_applicant:ERP_PAYMENT_APPLICANT:SUPER_ADMIN;approver:1:erp_b06_approver:ERP_PAYMENT_APPROVER:SUPER_ADMIN;cashier:1:erp_b06_cashier:ERP_PAYMENT_CASHIER:SUPER_ADMIN,ERP_PAYMENT_APPLICANT,ERP_PAYMENT_APPROVER'
            } elseif ($TaxPosting) {
                ';applicant:1:erp_b06_applicant:ERP_PAYMENT_APPLICANT:SUPER_ADMIN;approver:1:erp_b06_approver:ERP_PAYMENT_APPROVER:SUPER_ADMIN;cashier:1:erp_b06_cashier:ERP_PAYMENT_CASHIER:SUPER_ADMIN,ERP_PAYMENT_APPLICANT,ERP_PAYMENT_APPROVER;qa:1:erp_b09_qa:ERP_B09_QA:SUPER_ADMIN'
            } elseif ($ProjectPayment) {
                ';applicant:1:erp_b06_applicant:ERP_PROJECT_PAYMENT_APPLICANT:SUPER_ADMIN;approver:1:erp_b06_approver:ERP_PAYMENT_APPROVER:SUPER_ADMIN,ERP_PROJECT_PAYMENT_APPLICANT;outside:1:erp_b06_outside:ERP_PROJECT_PAYMENT_CASHIER:SUPER_ADMIN;cashier:1:erp_b06_cashier:ERP_PROJECT_PAYMENT_CASHIER:SUPER_ADMIN,ERP_PROJECT_PAYMENT_APPLICANT,ERP_PAYMENT_APPROVER'
            } else {
                ';applicant:1:erp_b06_applicant:ERP_PAYMENT_APPROVER:SUPER_ADMIN;approver:1:erp_b06_approver:ERP_PAYMENT_APPROVER:SUPER_ADMIN;outside:1:erp_b06_outside:ERP_PAYMENT_APPROVER:SUPER_ADMIN;cashier:1:erp_b06_cashier:ERP_B06_CASHIER:SUPER_ADMIN,ERP_PAYMENT_APPROVER'
            }
        }
    }
    if ($HrLeaveApproval) {
        $envs.ERP_LEAVE_WORKFLOW_TOKEN = $Model.services['omni-workflow'].environment.OMNI_INTERNAL_API_TOKEN
        if (!$envs.ERP_LEAVE_WORKFLOW_TOKEN) { throw '本机 Workflow 内部令牌未配置' }
        $grafana = $Model.services['grafana'].environment
        $envs.GRAFANA_QUALITY_USER = $grafana.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_QUALITY_PASSWORD = $grafana.GF_SECURITY_ADMIN_PASSWORD
        if (!$Setup) {
            $envs.WP008_FIXTURE_IDENTITIES += ';employee:1:erp_b10_employee:EMPLOYEE:SUPER_ADMIN;manager:1:erp_b10_manager:ERP_LEAVE_MANAGER:SUPER_ADMIN;recused:1:erp_b10_recused:EMPLOYEE:SUPER_ADMIN;hr:1:erp_b10_hr:ERP_LEAVE_HR:SUPER_ADMIN,HR_ADMIN;outside:1:erp_b10_outside:ERP_LEAVE_HR:SUPER_ADMIN;waiting:1:erp_b10_waiting:EMPLOYEE:SUPER_ADMIN'
        }
    }
    if ($OrderProjects -or $TaxReceipt -or $TaxReconciliation -or $PurchaseReturnCredit) {
        $grafana = $Model.services['grafana'].environment
        $envs.GRAFANA_QUALITY_USER = $grafana.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_QUALITY_PASSWORD = $grafana.GF_SECURITY_ADMIN_PASSWORD
        if (!$Setup) {
            $envs.WP008_FIXTURE_IDENTITIES += ';qa:1:erp_b09_qa:ERP_B09_QA:SUPER_ADMIN;outside:1:erp_b09_outside:ERP_B09_SALES:SUPER_ADMIN'
        }
    }
    if ($PaidCredit -and !$SettlePaidCredit) {
        $envs.ERP_PAID_CREDIT_INTERNAL_TOKEN = $Model.services['omni-finance'].environment.OMNI_INTERNAL_API_TOKEN
        if (!$envs.ERP_PAID_CREDIT_INTERNAL_TOKEN) { throw '缺少本机库存估值核对凭据' }
    }
    if ($ProjectLabor) {
        $envs.GRAFANA_QUALITY_USER = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_QUALITY_PASSWORD = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_PASSWORD
    }
    if ($ProjectProfit) {
        $grafana = $Model.services['grafana'].environment
        $envs.GRAFANA_QUALITY_USER = $grafana.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_QUALITY_PASSWORD = $grafana.GF_SECURITY_ADMIN_PASSWORD
        if (!$Setup) {
            $envs.WP008_FIXTURE_IDENTITIES += ';viewer:1:erp_b09_profit_viewer:ERP_B09_PROFIT_VIEWER:SUPER_ADMIN'
        }
    }
    if ($TradeLedger) {
        $grafana = $Model.services['grafana'].environment
        $envs.GRAFANA_QUALITY_USER = $grafana.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_QUALITY_PASSWORD = $grafana.GF_SECURITY_ADMIN_PASSWORD
        $envs.ERP_TRADE_INTERNAL_TOKEN = $Model.services['omni-finance'].environment.OMNI_INTERNAL_API_TOKEN
        if (!$envs.ERP_TRADE_INTERNAL_TOKEN) { throw '缺少本机库存估值和在制对账凭据' }
    }
    if ($PayrollInput) {
        $envs.GRAFANA_QUALITY_USER = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_QUALITY_PASSWORD = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_PASSWORD
        $envs.WP008_FIXTURE_IDENTITIES += ';employee:1:erp_b10_employee:EMPLOYEE:SUPER_ADMIN'
    }
    if ($BankStatement) {
        $envs.GRAFANA_QUALITY_USER = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_USER
        $envs.GRAFANA_QUALITY_PASSWORD = $Model.services['grafana'].environment.GF_SECURITY_ADMIN_PASSWORD
        $envs.ERP_BANK_PILOT_CUSTOMER = Read-Sql (Get-ServiceContainer 'mysql') `
            "SELECT id FROM omni_master.md_partner WHERE tenant_id=1 AND partner_code='CUS-PILOT-001' AND status=1;"
        if ($envs.ERP_BANK_PILOT_CUSTOMER -notmatch '^[1-9][0-9]*$') { throw '隔离银行场景的客户主数据无效' }
        if (!$Setup) { $envs.WP008_FIXTURE_IDENTITIES += ';observer:1:erp_b07_observer:ERP_B07_BANK_OBSERVER:SUPER_ADMIN' }
    }
    $shell = @'
set -eu
umask 077
mkdir -p /run/erp-repair/pilots
cd /build/workspace/omni-backend
report=/build/workspace/omni-backend/omni-auth/target/surefire-reports/TEST-com.omni.auth.e2e.LocalChallengeFixtureTest.xml
classpath=$(sed -n 's/.*name="surefire.test.class.path" value="\([^"]*\)".*/\1/p' "$report")
[ -n "$classpath" ]
exec java --enable-native-access=ALL-UNNAMED -cp "$classpath" com.omni.auth.e2e.Wp008TokenFixture
'@
    $forward = foreach ($name in $envs.Keys) { '-e'; $name }
    $previous = @{}
    try {
        foreach ($name in $envs.Keys) {
            $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
            Set-Item -LiteralPath "Env:\$name" -Value $envs[$name]
        }
        $fixtureTools = $tools + @('-f', 'docker/tools/compose.erp-repair.yaml')
        $sign = @('run', '--rm', '-T', '--entrypoint', 'sh') + $forward + @('-v', $private, 'backend', '-c', ($shell -replace [string][char]13, ''))
        $identityLog = @(docker compose @fixtureTools @sign 2>&1)
        $signExit = $LASTEXITCODE
        Save-Record "pilot-api-identity-$stamp.log" (@("exit=$signExit") + $identityLog)
        if ($signExit -ne 0) { throw '试点 API 身份夹具失败' }
        $run = @('run', '--rm', '--network', 'omni-stack_default', '-v', "$($root):/source:ro", '-v', $evidence,
            '-e', "ERP_REPAIR_API_TOKEN=$tokenPath", '-e', 'ERP_REPAIR_SCOPE=ERP-FIX-R10-S02')
        if ($TaxReconciliation) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B02-S04'
            $mysql = Get-ServiceContainer 'mysql'
            $footprintSql = @'
SELECT CONCAT_WS('|',
  (SELECT CONCAT(COUNT(*),':',COALESCE(SUM(CRC32(CONCAT_WS(':',id,status,posting_voucher_id,content_sha256))),0))
   FROM omni_finance.fin_tax_receipt WHERE tenant_id=1),
  (SELECT CONCAT(COUNT(*),':',COALESCE(MAX(id),0)) FROM omni_finance.fin_tax_receipt_conflict WHERE tenant_id=1),
  (SELECT CONCAT(COUNT(*),':',COALESCE(MAX(id),0)) FROM omni_finance.fin_voucher WHERE tenant_id=1));
'@
            $before = Read-Sql $mysql $footprintSql
            $taxLog = @(docker @run -v "$($private):ro" -e GRAFANA_QUALITY_USER -e GRAFANA_QUALITY_PASSWORD `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-tax-reconciliation.mjs 2>&1)
            $taxExit = $LASTEXITCODE
            $after = Read-Sql $mysql $footprintSql
            Save-Record "tax-batch-reconciliation-$stamp.log" (@("exit=$taxExit", "before=$before", "after=$after") + $taxLog)
            $taxLog | ForEach-Object { "$_" }
            if ($before -cne $after) { throw '只读对账改变了票据、差异历史或凭证' }
            if ($taxExit -ne 0) { throw "外部票据批次对账退出 $taxExit" }
            return
        }
        if ($TradeLedger) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B12-S01'
            $tradeLog = @(docker @run -v "$($private):ro" -e ERP_TRADE_INTERNAL_TOKEN `
                -e GRAFANA_QUALITY_USER -e GRAFANA_QUALITY_PASSWORD `
                'node:22-bookworm' node /source/scripts/fixtures/erp-business-trade-ledger.mjs 2>&1)
            $tradeExit = $LASTEXITCODE
            Save-Record "trade-ledger-$stamp.log" (@("exit=$tradeExit") + $tradeLog)
            $tradeLog | ForEach-Object { "$_" }
            if ($tradeExit -ne 0) { throw "商贸同账簿核对退出 $tradeExit" }
            return
        }
        if ($ClosingSnapshot) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B12-S03-CLOSING-SNAPSHOT'
            $snapshotLog = @(docker @run -v "$($private):ro" -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD `
                -e "ERP_RELEASE_WINDOW_START=$WindowStart" -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-closing-snapshot.mjs 2>&1)
            $snapshotExit = $LASTEXITCODE
            Save-Record "closing-snapshot-$stamp.log" (@("exit=$snapshotExit") + $snapshotLog)
            $snapshotLog | ForEach-Object { "$_" }
            if ($snapshotExit -ne 0) { throw "关账快照验收退出 $snapshotExit" }
            return
        }
        if ($historicalClose) {
            $run[$run.Length - 1] = if ($ReleaseRehearsal) { 'ERP_REPAIR_SCOPE=ERP-B12-S03-RELEASE' } else { 'ERP_REPAIR_SCOPE=ERP-B12-S03' }
            $mysql = Get-ServiceContainer 'mysql'
            $footprint = @'
SELECT COUNT(*), COALESCE(SUM(CRC32(CONCAT_WS(':',id,status,total_debit,total_credit,source_action_id))),0)
FROM omni_finance.fin_voucher WHERE tenant_id=1 AND period_code='2026-09';
SELECT COUNT(*), COALESCE(SUM(CRC32(CONCAT_WS(':',l.id,l.account_code,l.debit_amount,l.credit_amount))),0)
FROM omni_finance.fin_voucher_line l JOIN omni_finance.fin_voucher v ON v.tenant_id=l.tenant_id AND v.id=l.voucher_id
WHERE v.tenant_id=1 AND v.period_code='2026-09';
'@
            $before = @((Read-ClosedFingerprint $mysql)) + @(Read-Sql $mysql $footprint)
            $run += @('-v', "$($private):ro", '-e', 'GRAFANA_PILOT_USER', '-e', 'GRAFANA_PILOT_PASSWORD',
                '-v', 'omni-stack_erp-repair-evidence:/history:ro')
            if ($ReleaseRehearsal) {
                $logName = 'release-rehearsal'
                $reviewLog = @(docker @run -e "ERP_RELEASE_WINDOW_START=$WindowStart" `
                    'node:22-bookworm' node /source/scripts/fixtures/erp-business-release-rehearsal.mjs 2>&1)
            } else {
                $logName = 'financial-statements'
                $reviewLog = @(docker @run -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                    'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-financial-statements.mjs 2>&1)
            }
            $reviewExit = $LASTEXITCODE
            $after = @((Read-ClosedFingerprint $mysql)) + @(Read-Sql $mysql $footprint)
            Save-Record "$logName-$stamp.log" (@("exit=$reviewExit", 'before') + $before + @('after') + $after + $reviewLog)
            $reviewLog | ForEach-Object { "$_" }
            if (($before -join [char]10) -cne ($after -join [char]10)) { throw '只读复核改变了原关账批次或凭证' }
            if ($reviewExit -ne 0) { throw "$logName 退出 $reviewExit" }
            return
        }
        if ($OpeningCutover) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B11-S02-CUTOVER'
            $phase = if ($Setup) { 'setup' } else { 'verify' }
            $log = @(docker @run -v "$($private):ro" -e ERP_CUTOVER_LEGAL_ID -e ERP_CUTOVER_SKU -e ERP_CUTOVER_CUSTOMER `
                -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD 'node:22-bookworm' `
                node /source/scripts/fixtures/erp-business-opening-cutover.mjs $phase 2>&1)
            $exitCode = $LASTEXITCODE
            Save-Record "opening-cutover-$phase-$stamp.log" (@("exit=$exitCode") + $log)
            $log | ForEach-Object { "$_" }
            if ($exitCode -ne 0) { throw "期初整体切换 $phase 验收失败" }
            if (!$Setup) {
                $footprint = @(Read-Sql (Get-ServiceContainer 'mysql') @'
SELECT COUNT(*),MAX(status),MAX(JSON_LENGTH(JSON_EXTRACT(review_json, '$.checks')))
FROM omni_finance.fin_opening_cutover WHERE tenant_id=1 AND cutover_key='ERP-B11-S02-CUTOVER';
SELECT COUNT(*),SUM(total_debit),SUM(total_credit)
FROM omni_finance.fin_voucher WHERE tenant_id=1 AND source_action_id='ERP-B11-S02-CUTOVER-GL' AND status='POSTED';
SELECT COUNT(*),COUNT(DISTINCT business_date),SUM(reversal_of IS NOT NULL)
FROM omni_finance.fin_voucher WHERE tenant_id=1 AND source_action_id IN ('ERP-B11-S02-CUTOVER-ERROR','ERP-B11-S02-CUTOVER-CORRECT');
SELECT COUNT(*) FROM omni_finance.fin_voucher WHERE tenant_id=1 AND posting_type='ASSET_CAPITALIZE'
  AND source_action_id IN ('CAPITALIZE:CUTOVER-APPROVED-ASSET','CAPITALIZE:CUTOVER-FUTURE-ASSET');
'@)
                Save-Record "opening-cutover-footprint-$stamp.tsv" $footprint
                if (($footprint -join '|') -cne "1`tACTIVE`t6|1`t320.00`t320.00|2`t1`t1|1") {
                    throw '账簿启用、原凭证、更正或恢复过账的库内足迹不符'
                }
            }
            return
        }
        if ($AssetOpening) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B11-S02-ASSET-OPENING'
            $log = @(docker @run -v "$($private):ro" -e ERP_ASSET_OPENING_LEGAL_ID -e ERP_ASSET_OPENING_INTERNAL_TOKEN `
                -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD 'node:22-bookworm' node /source/scripts/fixtures/erp-business-asset-opening.mjs 2>&1)
            $exitCode = $LASTEXITCODE
            Save-Record "asset-opening-verify-$stamp.log" (@("exit=$exitCode") + $log)
            $log | ForEach-Object { "$_" }
            if ($exitCode -ne 0) { throw '固定资产期初联合验收失败' }
            $footprint = @(Read-Sql (Get-ServiceContainer 'mysql') @'
SELECT COUNT(*),SUM(purchase_amount) FROM omni_asset.ast_asset
WHERE tenant_id=1 AND opening_source_system='ERP-ASSET-OPENING-PILOT' AND opening_date='2026-11-01';
SELECT COUNT(*),SUM(a.original_cost),SUM(a.accumulated_depreciation),SUM(a.net_value)
FROM omni_finance.fin_fixed_asset a JOIN omni_finance.fin_opening_batch b ON a.voucher_id=b.voucher_id AND a.tenant_id=b.tenant_id
WHERE b.tenant_id=1 AND b.batch_key='ERP-B11-S02-ASSET-OPENING' AND a.opening_date='2026-11-01';
SELECT COUNT(*),SUM(p.amount),SUM(p.status='POSTED'),MIN(p.period_code) FROM omni_finance.fin_depreciation_plan p
JOIN omni_finance.fin_fixed_asset a ON p.fixed_asset_id=a.id AND p.tenant_id=a.tenant_id
JOIN omni_finance.fin_opening_batch b ON a.voucher_id=b.voucher_id AND a.tenant_id=b.tenant_id
WHERE b.tenant_id=1 AND b.batch_key='ERP-B11-S02-ASSET-OPENING' AND a.opening_date='2026-11-01';
SELECT COUNT(*) FROM omni_finance.fin_voucher v
WHERE v.tenant_id=1 AND v.posting_type='ASSET_CAPITALIZE' AND v.source_action_id IN
  (SELECT CONCAT('CAPITALIZE:',a.asset_no) FROM omni_finance.fin_fixed_asset a JOIN omni_finance.fin_opening_batch b
    ON a.voucher_id=b.voucher_id AND a.tenant_id=b.tenant_id
   WHERE b.tenant_id=1 AND b.batch_key='ERP-B11-S02-ASSET-OPENING' AND a.opening_date='2026-11-01');
'@)
            Save-Record "asset-opening-footprint-$stamp.tsv" $footprint
            if (($footprint -join '|') -cne "2`t1420.00|2`t1420.00`t680.00`t740.00|12`t720.00`t1`t2026-11|0") {
                throw '资产原值、折旧、总账或计划记录足迹不符'
            }
            return
        }
        if ($OrderOpening) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B11-S02-ORDER-OPENING'
            if ($Setup) {
                $log = @(docker @run -v "$($private):ro" 'node:22-bookworm' `
                    node /source/scripts/fixtures/erp-business-receipt-quality.mjs roles 2>&1)
                $exitCode = $LASTEXITCODE
                Save-Record "order-opening-roles-$stamp.log" (@("exit=$exitCode") + $log)
                $log | ForEach-Object { "$_" }
                if ($exitCode -ne 0) { throw '未结采购的独立质检岗位准备失败' }
            } else {
                $log = @(docker @run -v "$($private):ro" -e ERP_ORDER_OPENING_SKU -e ERP_OPENING_CUSTOMER `
                    -e ERP_ORDER_OPENING_INTERNAL_TOKEN -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD 'node:22-bookworm' `
                    node /source/scripts/fixtures/erp-business-order-opening.mjs 2>&1)
                $exitCode = $LASTEXITCODE
                Save-Record "order-opening-verify-$stamp.log" (@("exit=$exitCode") + $log)
                $log | ForEach-Object { "$_" }
                if ($exitCode -ne 0) { throw '未结订单验收失败' }
                $footprint = @(Read-Sql (Get-ServiceContainer 'mysql') @'
SELECT COUNT(*),SUM(total_amount) FROM omni_procurement.proc_purchase_order
WHERE tenant_id=1 AND source_type='OPENING' AND opening_source_key='LEGACY-TRADE:LEGACY-PO-01';
SELECT COUNT(*),SUM(total_amount) FROM omni_sales.sal_order
WHERE tenant_id=1 AND quote_id IS NULL AND opening_source_key='LEGACY-TRADE:LEGACY-SO-01';
SELECT COUNT(*),SUM(quantity),SUM(value) FROM omni_inventory.inv_stock_movement
WHERE tenant_id=1 AND source_domain='SALES' AND source_action_id IN ('ERP-B11-S02-ORDER-OPENING-D1','ERP-B11-S02-ORDER-OPENING-D2');
SELECT COUNT(*),SUM(quantity),SUM(remaining_quantity) FROM omni_inventory.inv_reservation
WHERE tenant_id=1 AND status='CONSUMED' AND source_action_id='ERP-B11-S02-ORDER-OPENING-R';
'@)
                Save-Record "order-opening-footprint-$stamp.tsv" $footprint
                if (($footprint -join '|') -cne "1`t400.0000|1`t54.00|2`t2.000000`t26.90|1`t2.000000`t0.000000") {
                    throw '旧账未结单、预留或交付流水足迹不符'
                }
            }
            return
        }
        if ($SubledgerOpening) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B11-S02-SUBLEDGER-OPENING'
            if ($Setup) {
                $roleLog = @(docker @run -v "$($private):ro" -e ERP_PAYMENT_WORKFLOW_TOKEN -e ERP_PAYMENT_PILOT_LEDGER_ID `
                    'node:22-bookworm' node /source/scripts/fixtures/erp-business-payment-approval.mjs roles 2>&1)
                $roleExit = $LASTEXITCODE
                Save-Record "subledger-opening-roles-$stamp.log" (@("exit=$roleExit") + $roleLog)
                $roleLog | ForEach-Object { "$_" }
                if ($roleExit -ne 0) { throw '往来期初付款岗位准备失败' }
                Prepare-PaymentApprovalScopes
            }
            $mode = if ($Setup) { 'setup' } else { 'verify' }
            $openingLog = @(docker @run -v "$($private):ro" -e ERP_OPENING_CUSTOMER `
                -e GRAFANA_QUALITY_USER -e GRAFANA_QUALITY_PASSWORD 'node:22-bookworm' `
                node /source/scripts/fixtures/erp-business-subledger-opening.mjs $mode 2>&1)
            $openingExit = $LASTEXITCODE
            Save-Record "subledger-opening-$mode-$stamp.log" (@("exit=$openingExit") + $openingLog)
            $openingLog | ForEach-Object { "$_" }
            if ($openingExit -ne 0) { throw "往来期初 $mode 退出 $openingExit" }
            if (!$Setup) {
                $footprint = @(Read-Sql (Get-ServiceContainer 'mysql') @'
SELECT item.side, COUNT(*), SUM(item.original_amount), SUM(item.settled_amount), SUM(item.outstanding_amount)
FROM omni_finance.fin_opening_subledger_item item
WHERE item.tenant_id=1 AND item.source_system='LEGACY-TRADE' GROUP BY item.side ORDER BY item.side;
SELECT COUNT(DISTINCT voucher.id), COUNT(DISTINCT item.invoice_id)
FROM omni_finance.fin_voucher voucher JOIN omni_finance.fin_opening_batch batch ON batch.voucher_id=voucher.id
JOIN omni_finance.fin_opening_subledger_item item ON item.opening_batch_id=batch.id
WHERE voucher.tenant_id=1 AND voucher.status='POSTED' AND voucher.source_action_id='ERP-B11-S02-SUBLEDGER-OPENING';
SELECT COUNT(*), SUM(amount) FROM omni_finance.fin_receipt
WHERE tenant_id=1 AND request_id='ERP-B11-S02-SUBLEDGER-OPENING-RECEIPT' AND status='CONFIRMED';
SELECT COUNT(*), SUM(amount) FROM omni_finance.fin_payment
WHERE tenant_id=1 AND request_id='ERP-B11-S02-SUBLEDGER-OPENING-PAYMENT' AND status='CONFIRMED';
'@)
                Save-Record "subledger-opening-footprint-$stamp.tsv" $footprint
                if (($footprint -join '|') -cne "AP`t1`t100.00`t40.00`t60.00|AR`t2`t100.00`t30.00`t70.00|1`t3|1`t25.00|1`t15.00") {
                    throw '往来期初控制额、原凭证、收款或付款数量不符'
                }
            }
            return
        }
        if ($InventoryOpening) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B11-S02-INVENTORY-OPENING'
            $mode = if ($Setup) { 'setup' } else { 'verify' }
            $openingLog = @(docker @run -v "$($private):ro" -e ERP_OPENING_INTERNAL_TOKEN `
                -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD 'node:22-bookworm' `
                node /source/scripts/fixtures/erp-business-inventory-opening.mjs $mode 2>&1)
            $openingExit = $LASTEXITCODE
            Save-Record "inventory-opening-$mode-$stamp.log" (@("exit=$openingExit") + $openingLog)
            $openingLog | ForEach-Object { "$_" }
            if ($openingExit -ne 0) { throw "库存期初验收 $mode 退出 $openingExit" }
            if (!$Setup) {
                $footprint = @(Read-Sql (Get-ServiceContainer 'mysql') @'
SELECT COUNT(*),COALESCE(SUM(total_value),0) FROM omni_inventory.inv_opening_batch WHERE tenant_id=1;
SELECT COUNT(*),COALESCE(SUM(quantity),0),COALESCE(SUM(value),0) FROM omni_inventory.inv_stock_movement
WHERE tenant_id=1 AND source_domain='OPENING';
SELECT COUNT(*),COALESCE(SUM(quantity),0),COALESCE(SUM(value),0) FROM omni_inventory.inv_batch
WHERE tenant_id=1 AND source_action_id LIKE 'OPENING:%';
SELECT COUNT(*) FROM omni_inventory.sys_mq_message WHERE tenant_id=1 AND msg_key LIKE 'OPENING:%';
SELECT COUNT(*) FROM omni_finance.fin_voucher WHERE tenant_id=1 AND status='POSTED' AND source_domain='OPENING';
'@)
                Save-Record "inventory-opening-footprint-$stamp.tsv" $footprint
                if (($footprint -join '|') -cne "1`t100.00|3`t8.000000`t100.00|1`t3.000000`t32.75|0|1") {
                    throw '库存期初的流水、批次、消息或凭证数量不符'
                }
            }
            return
        }
        if ($ManufacturingCostBaseline) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B08-S01'
            $costLog = @(docker @run -v "$($private):ro" -e ERP_MFG_INTERNAL_TOKEN `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-manufacturing-opening.mjs 2>&1)
            $costExit = $LASTEXITCODE
            Save-Record "manufacturing-opening-$stamp.log" (@("exit=$costExit") + $costLog)
            $costLog | ForEach-Object { "$_" }
            if ($costExit -ne 0) { throw '制造隔离期初对账未通过' }
            return
        }
        if ($ManufacturingOperationCost) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B08-S02'
            foreach ($phase in @('pending', 'posted')) {
                if ($phase -eq 'posted') { Enable-ManufacturingOperationPilotRule }
                $operationLog = @(docker @run -v "$($private):ro" -e ERP_MFG_INTERNAL_TOKEN `
                    -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD `
                    -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                    'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-manufacturing-operation.mjs $phase 2>&1)
                $operationExit = $LASTEXITCODE
                Save-Record "manufacturing-operation-$phase-$stamp.log" (@("exit=$operationExit") + $operationLog)
                $operationLog | ForEach-Object { "$_" }
                if ($operationExit -ne 0) { throw "隔离工序成本验收 $phase 失败" }
            }
            Test-ManufacturingOperationReceipt
            return
        }
        if ($ManufacturingCostCompletion) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B08-S03'
            $mode = if ($Setup) { 'roles' } else { 'completion' }
            $fixture = if ($Setup) { 'erp-business-receipt-quality.mjs' } else { 'erp-business-manufacturing-completion.mjs' }
            $valuationLog = @(docker @run -v "$($private):ro" -e ERP_MFG_INTERNAL_TOKEN `
                -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node "/source/scripts/fixtures/$fixture" $mode 2>&1)
            $valuationExit = $LASTEXITCODE
            Save-Record "manufacturing-completion-$mode-$stamp.log" (@("exit=$valuationExit") + $valuationLog)
            $valuationLog | ForEach-Object { "$_" }
            if ($valuationExit -ne 0) { throw "完工入库与报废验收 $mode 失败" }
            return
        }
        if ($ManufacturingCloseReview) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B08-S04'
            $mysql = Get-ServiceContainer 'mysql'
            $footprint = @'
SELECT l.id, l.legal_entity_code, l.base_currency, p.start_date, p.end_date, p.status
FROM omni_finance.fin_ledger l JOIN omni_finance.fin_period p ON p.tenant_id=l.tenant_id AND p.ledger_id=l.id
WHERE l.tenant_id=1 AND l.ledger_code='LEDGER-PILOT-01' AND l.status=1 AND p.period_code='2026-11';
SELECT COUNT(*), COALESCE(SUM(CRC32(CONCAT_WS(':',id,status,total_debit,total_credit))),0)
FROM omni_finance.fin_voucher WHERE tenant_id=1 AND period_code='2026-11';
SELECT COUNT(*), COALESCE(SUM(CRC32(CONCAT_WS(':',id,status,closing_voucher_id))),0)
FROM omni_finance.fin_closing_batch WHERE tenant_id=1 AND period_code='2026-11';
'@
            $before = @(Read-Sql $mysql $footprint)
            if ($before.Count -ne 3 -or $before[0] -cnotmatch '^([1-9][0-9]*)\tLE-PILOT-01\tCNY\t2026-11-01\t2026-11-30\tOPEN$') {
                throw '制造月结复核需要同法人、同账簿及原隔离开放期'
            }
            $ledgerId = ($before[0] -split '\t')[0]
            $reviewLog = @(docker @run -v "$($private):ro" -e ERP_MFG_INTERNAL_TOKEN `
                -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD `
                'node:22-bookworm' node /source/scripts/fixtures/erp-business-manufacturing-close-review.mjs $ledgerId 2>&1)
            $reviewExit = $LASTEXITCODE
            $after = @(Read-Sql $mysql $footprint)
            Save-Record "manufacturing-close-review-$stamp.log" (@("exit=$reviewExit", 'before') + $before + @('after') + $after + $reviewLog)
            $reviewLog | ForEach-Object { "$_" }
            if (($before -join [char]10) -cne ($after -join [char]10)) { throw '只读复核改变了正式期间、凭证或关账批次' }
            if ($reviewExit -ne 0) { throw "制造期末复核退出 $reviewExit" }
            return
        }
        if ($ManufacturingCloseExecute) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B08-S04-CLOSE'
            $mysql = Get-ServiceContainer 'mysql'
            $footprint = @'
SELECT l.id, l.legal_entity_code, l.base_currency, p.start_date, p.end_date, p.status
FROM omni_finance.fin_ledger l JOIN omni_finance.fin_period p ON p.tenant_id=l.tenant_id AND p.ledger_id=l.id
WHERE l.tenant_id=1 AND l.ledger_code='LEDGER-PILOT-01' AND l.status=1 AND p.period_code='2026-11';
SELECT COUNT(*), COALESCE(SUM(CRC32(CONCAT_WS(':',id,status,total_debit,total_credit))),0)
FROM omni_finance.fin_voucher WHERE tenant_id=1 AND period_code='2026-11';
SELECT COUNT(*), COALESCE(SUM(CRC32(CONCAT_WS(':',id,status,closing_voucher_id))),0)
FROM omni_finance.fin_closing_batch WHERE tenant_id=1 AND period_code='2026-11';
'@
            $before = @(Read-Sql $mysql $footprint)
            if ($before.Count -ne 3 -or $before[0] -cnotmatch '^([1-9][0-9]*)\tLE-PILOT-01\tCNY\t2026-11-01\t2026-11-30\t(OPEN|CLOSED)$') {
                throw '制造正式月结需要同法人、同账簿及 2026-11 期间'
            }
            $ledgerId = ($before[0] -split '\t')[0]
            $closeLog = @(docker @run -v "$($private):ro" -e ERP_MFG_INTERNAL_TOKEN `
                -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD `
                'node:22-bookworm' node /source/scripts/fixtures/erp-business-manufacturing-close-execute.mjs $ledgerId 2>&1)
            $closeExit = $LASTEXITCODE
            $after = @(Read-Sql $mysql $footprint)
            Save-Record "manufacturing-close-execute-$stamp.log" (@("exit=$closeExit", 'before') + $before + @('after') + $after + $closeLog)
            $closeLog | ForEach-Object { "$_" }
            if ($closeExit -ne 0) { throw "制造 2026-11 正式月结退出 $closeExit" }
            if ($after[0] -cnotmatch '\tCLOSED$') { throw '制造 2026-11 月结后期间未变为 CLOSED' }
            return
        }
        if ($SimulatedTax) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-V11-SIM-TAX'
            $simLog = @(docker @run -v "$($private):ro" -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD `
                'node:22-bookworm' node /source/scripts/simulators/tax-platform.mjs 2>&1)
            $simExit = $LASTEXITCODE
            Save-Record "sim-tax-$stamp.log" (@("exit=$simExit") + $simLog)
            $simLog | ForEach-Object { "$_" }
            if ($simExit -ne 0) { throw "模拟外部财税平台联验退出 $simExit" }
            return
        }
        if ($SimulatedBank) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-V11-SIM-BANK'
            $simLog = @(docker @run -v "$($private):ro" -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD `
                'node:22-bookworm' node /source/scripts/simulators/bank.mjs 2>&1)
            $simExit = $LASTEXITCODE
            Save-Record "sim-bank-$stamp.log" (@("exit=$simExit") + $simLog)
            $simLog | ForEach-Object { "$_" }
            if ($simExit -ne 0) { throw "模拟外部银行联验退出 $simExit" }
            return
        }
        if ($SimulatedPayroll) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-V11-SIM-PAYROLL'
            $simLog = @(docker @run -v "$($private):ro" -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD `
                'node:22-bookworm' node /source/scripts/simulators/payroll-platform.mjs 2>&1)
            $simExit = $LASTEXITCODE
            Save-Record "sim-payroll-$stamp.log" (@("exit=$simExit") + $simLog)
            $simLog | ForEach-Object { "$_" }
            if ($simExit -ne 0) { throw "模拟外部薪资平台联验退出 $simExit" }
            return
        }
        if ($ClosingRecovery) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B08-CLOSING-RECOVERY'
            $mysql = Get-ServiceContainer 'mysql'
            $versionQuery = @'
SELECT c.version, CURRENT_DATE() > p.end_date FROM omni_finance.fin_closing_batch c
JOIN omni_finance.fin_period p ON p.id=c.period_id AND p.tenant_id=c.tenant_id AND p.ledger_id=c.ledger_id
WHERE c.tenant_id=1 AND c.id=2124281455095205890 AND c.batch_key='ERP-B05-S03-BLOCK-CLOSE'
  AND c.status='BLOCKED' AND c.closing_voucher_id IS NULL AND p.period_code='2026-11' AND p.status='OPEN';
'@
            $footprint = @'
SELECT COUNT(*), COALESCE(SUM(CRC32(CONCAT_WS(':',id,status,batch_key,closing_voucher_id))),0)
FROM omni_finance.fin_closing_batch WHERE tenant_id=1;
SELECT COUNT(*), COALESCE(SUM(CRC32(CONCAT_WS(':',id,status,posting_type,total_debit,total_credit))),0)
FROM omni_finance.fin_voucher WHERE tenant_id=1;
'@
            $versionBefore, $periodEnded = (Read-Sql $mysql $versionQuery) -split '\t'
            if ($versionBefore -notmatch '^\d+$' -or $periodEnded -notin @('0', '1')) {
                throw '缺少原盘点隔离账的已阻断关账批次或截止状态'
            }
            $before = @(Read-Sql $mysql $footprint)
            $recoveryLog = @(docker @run -v "$($private):ro" -e GRAFANA_PILOT_USER -e GRAFANA_PILOT_PASSWORD `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-closing-recovery.mjs 2>&1)
            $recoveryExit = $LASTEXITCODE
            $after = @(Read-Sql $mysql $footprint)
            $versionAfter, $periodEndedAfter = (Read-Sql $mysql $versionQuery) -split '\t'
            Save-Record "closing-recovery-$stamp.log" (@("exit=$recoveryExit", "periodEnded=$periodEnded", "versionBefore=$versionBefore", "versionAfter=$versionAfter", 'before') + $before + @('after') + $after + $recoveryLog)
            $recoveryLog | ForEach-Object { "$_" }
            if (($before -join [char]10) -cne ($after -join [char]10) -or $versionAfter -notmatch '^\d+$') {
                throw '关账重试改变了凭证、批次数量或隔离开放状态'
            }
            if ($recoveryExit -ne 0) { throw "关账恢复验收退出 $recoveryExit" }
            $expectedBump = if ($periodEnded -eq '1') { 2 } else { 0 }
            if ($periodEndedAfter -ne $periodEnded -or [int]$versionAfter -ne ([int]$versionBefore + $expectedBump)) {
                throw '原批次的检查版本与业务截止状态不符'
            }
            return
        }
        if ($StocktakeResolution) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B05-S03'
            $phases = if ($Setup) { @('roles') } else { @('cases', 'locked') }
            $testPeriodLocked = $false
            try {
                foreach ($phase in $phases) {
                    if ($phase -eq 'locked') {
                        Set-StocktakeFixturePeriod 'CLOSED'
                        $testPeriodLocked = $true
                    }
                    $resolutionLog = @(docker @run -v "$($private):ro" -e 'GRAFANA_PILOT_USER' -e 'GRAFANA_PILOT_PASSWORD' `
                        -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                        'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-stocktake-resolution.mjs $phase 2>&1)
                    $resolutionExit = $LASTEXITCODE
                    Save-Record "stocktake-resolution-$phase-$stamp.log" (@("exit=$resolutionExit") + $resolutionLog)
                    $resolutionLog | ForEach-Object { "$_" }
                    if ($resolutionExit -ne 0) { throw "盘点处置联验 $phase 退出 $resolutionExit" }
                    if ($phase -eq 'roles') { Prepare-StocktakeApprovalScopes }
                }
            } finally {
                if ($testPeriodLocked) { Set-StocktakeFixturePeriod 'OPEN' }
            }
            if (!$Setup) { Invoke-StocktakeResolutionReplay }
            return
        }
        if ($StocktakePending) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B05-S02'
            $phase = if ($Setup) { 'roles' } else { 'business' }
            $stocktakeLog = @(docker @run -v "$($private):ro" -e 'GRAFANA_PILOT_USER' -e 'GRAFANA_PILOT_PASSWORD' `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-stocktake-pending.mjs $phase 2>&1)
            $stocktakeExit = $LASTEXITCODE
            Save-Record "stocktake-pending-$phase-$stamp.log" (@("exit=$stocktakeExit") + $stocktakeLog)
            $stocktakeLog | ForEach-Object { "$_" }
            if ($stocktakeExit -ne 0) { throw "库存盘点联验 $phase 退出 $stocktakeExit" }
            if (!$Setup) { Test-StocktakeEventReplay }
            return
        }
        if ($PurchaseReturnCredit) {
            $phase = if ($SettlePaidCredit) { 'purchase-credit-settlement' } elseif ($PaidCredit) { 'paid-purchase-credit' } else { 'purchase-return-credit' }
            $run[$run.Length - 1] = if ($SettlePaidCredit) { 'ERP_REPAIR_SCOPE=ERP-B04-S03-SETTLEMENT' } elseif ($PaidCredit) { 'ERP_REPAIR_SCOPE=ERP-B04-S03-PAID' } else { 'ERP_REPAIR_SCOPE=ERP-B04-S03' }
            $creditEnvironment = if ($PaidCredit -and !$SettlePaidCredit) { @('-e', 'ERP_PAID_CREDIT_INTERNAL_TOKEN') } else { @() }
            $creditLog = @(docker @run -v "$($private):ro" -e GRAFANA_QUALITY_USER -e GRAFANA_QUALITY_PASSWORD @creditEnvironment `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node "/source/scripts/fixtures/erp-business-$phase.mjs" 2>&1)
            $creditExit = $LASTEXITCODE
            Save-Record "$phase-$stamp.log" (@("exit=$creditExit") + $creditLog)
            $creditLog | ForEach-Object { "$_" }
            if ($creditExit -ne 0) { throw '隔离采购红字贷项验收失败' }
            if (!$PaidCredit) { Invoke-PurchaseReturnCreditReplay }
            return
        }
        if ($TaxPosting) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B02-S03'
            if ($Setup) {
                $phase = 'roles'
                $taxLog = @(docker @run -v "$($private):ro" -e 'ERP_PAYMENT_WORKFLOW_TOKEN' -e 'ERP_PAYMENT_PILOT_LEDGER_ID' `
                    'node:22-bookworm' node /source/scripts/fixtures/erp-business-payment-approval.mjs roles 2>&1)
            } else {
                $phase = 'business'
                $taxLog = @(docker @run -v "$($private):ro" -e 'GRAFANA_QUALITY_USER' -e 'GRAFANA_QUALITY_PASSWORD' `
                    -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                    'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-tax-posting.mjs 2>&1)
            }
            $taxExit = $LASTEXITCODE
            Save-Record "tax-posting-$phase-$stamp.log" (@("exit=$taxExit") + $taxLog)
            $taxLog | ForEach-Object { "$_" }
            if ($taxExit -ne 0) { throw "外部票据过账 $phase 退出 $taxExit" }
            if ($Setup) { Prepare-PaymentApprovalScopes }
            else { Test-TaxPostingFootprint }
            return
        }
        if ($TaxReceipt) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B02-S02'
            $taxLog = @(docker @run -v "$($private):ro" -e GRAFANA_QUALITY_USER -e GRAFANA_QUALITY_PASSWORD `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-tax-receipts.mjs 2>&1)
            $taxExit = $LASTEXITCODE
            Save-Record "tax-receipts-$stamp.log" (@("exit=$taxExit") + $taxLog)
            $taxLog | ForEach-Object { "$_" }
            if ($taxExit -ne 0) { throw "税务快照与票据联验退出 $taxExit" }
            $mysql = Get-ServiceContainer 'mysql'
            $footprint = Read-Sql $mysql @'
SELECT CONCAT(
  (SELECT COUNT(*) FROM omni_finance.fin_supplier_invoice
   WHERE tenant_id=1 AND invoice_no='ERP-B02-S02-UNSAFE-AP'), '/',
  (SELECT COUNT(*) FROM omni_finance.fin_ar_invoice
   WHERE tenant_id=1 AND invoice_no='ERP-B02-S02-UNSAFE-AR'));
'@
            if ($footprint -ne '0/0') { throw '含税票据不应产生旧版应付或应收凭证' }
            Save-Record "no-untaxed-posting-$stamp.txt" @("ap/ar=$footprint")
            return
        }
        if ($OrderProjects) {
            $phase = if ($Setup) { 'roles' } else { 'business' }
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B09-S01'
            $projectLog = @(docker @run -v "$($private):ro" -e 'GRAFANA_QUALITY_USER' -e 'GRAFANA_QUALITY_PASSWORD' `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-order-projects.mjs $phase 2>&1)
            $projectExit = $LASTEXITCODE
            Save-Record "order-projects-$phase-$stamp.log" (@("exit=$projectExit") + $projectLog)
            $projectLog | ForEach-Object { "$_" }
            if ($projectExit -ne 0) { throw "单据行项目联验 $phase 退出 $projectExit" }
            return
        }
        if ($ProjectProfit) {
            $phase = if ($Setup) { 'roles' } else { 'business' }
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B09-S02'
            $profitLog = @(docker @run -v "$($private):ro" -e GRAFANA_QUALITY_USER -e GRAFANA_QUALITY_PASSWORD `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-project-profit.mjs $phase 2>&1)
            $profitExit = $LASTEXITCODE
            Save-Record "project-profit-$phase-$stamp.log" (@("exit=$profitExit") + $profitLog)
            $profitLog | ForEach-Object { "$_" }
            if ($profitExit -ne 0) { throw "项目凭证归集联验 $phase 退出 $profitExit" }
            return
        }
        if ($HrLeaveApproval) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B10-S01'
            $phases = if ($Setup) { @('roles') } else { @('cases', 'finish') }
            foreach ($phase in $phases) {
                $leaveLog = @(docker @run -v "$($private):ro" -e 'ERP_LEAVE_WORKFLOW_TOKEN' -e 'GRAFANA_QUALITY_USER' -e 'GRAFANA_QUALITY_PASSWORD' `
                    -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                    'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-hr-leave.mjs $phase 2>&1)
                $leaveExit = $LASTEXITCODE
                Save-Record "hr-leave-$phase-$stamp.log" (@("exit=$leaveExit") + $leaveLog)
                $leaveLog | ForEach-Object { "$_" }
                if ($leaveExit -ne 0) { throw "休假联验 $phase 退出 $leaveExit" }
                if ($phase -eq 'roles') { Prepare-HrLeaveScopes }
                if ($phase -eq 'cases') { Prepare-HrLeaveRecovery }
                if ($phase -eq 'finish') { Invoke-HrLeaveReplay }
            }
            return
        }
        if ($PayrollInput) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B10-S02'
            $inputLog = @(docker @run -v "$($private):ro" -e GRAFANA_QUALITY_USER -e GRAFANA_QUALITY_PASSWORD `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-payroll-input.mjs 2>&1)
            $inputExit = $LASTEXITCODE
            Save-Record "payroll-input-$stamp.log" (@("exit=$inputExit") + $inputLog)
            $inputLog | ForEach-Object { "$_" }
            if ($inputExit -ne 0) { throw "工资输入批次联验退出 $inputExit" }
            return
        }
        if ($PayrollPayment) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B10-S03'
            if ($Setup) {
                $roleLog = @(docker @run -v "$($private):ro" -e ERP_PAYMENT_WORKFLOW_TOKEN -e ERP_PAYMENT_PILOT_LEDGER_ID `
                    'node:22-bookworm' node /source/scripts/fixtures/erp-business-payment-approval.mjs roles 2>&1)
                $roleExit = $LASTEXITCODE
                Save-Record "payroll-payment-roles-$stamp.log" (@("exit=$roleExit") + $roleLog)
                if ($roleExit -ne 0) { throw ($roleLog -join [char]10) }
                Prepare-PaymentApprovalScopes
                return
            }
            $rule = Get-PayrollRuleStatus
            if ($rule -notin @('DRAFT', 'ACTIVE')) { throw '隔离工资规则状态不明' }
            $phases = @('approval', 'locked', 'payment')
            if ($rule -eq 'DRAFT') { $phases = @('draft') + $phases }
            foreach ($phase in $phases) {
                if ($phase -eq 'locked' -and (Read-Sql (Get-ServiceContainer 'mysql') `
                        "SELECT payment_status FROM omni_finance.fin_payroll_handoff WHERE tenant_id=1 AND batch_key='ERP-B10-S03-BATCH';") -eq 'CONFIRMED') {
                    continue
                }
                if ($phase -eq 'locked') { Set-PayrollFixturePeriod 'CLOSED' }
                try {
                    $payrollLog = @(docker @run -v "$($private):ro" -e GRAFANA_QUALITY_USER -e GRAFANA_QUALITY_PASSWORD `
                        -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                        'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-payroll-payment.mjs $phase 2>&1)
                    $payrollExit = $LASTEXITCODE
                } finally {
                    if ($phase -eq 'locked') { Set-PayrollFixturePeriod 'OPEN' }
                }
                Save-Record "payroll-payment-$phase-$stamp.log" (@("exit=$payrollExit") + $payrollLog)
                $payrollLog | ForEach-Object { "$_" }
                if ($payrollExit -ne 0) { throw "工资付款联验 $phase 退出 $payrollExit" }
                if ($phase -eq 'draft') { Enable-PayrollTrialRule }
            }
            Test-PayrollPaymentRecords
            return
        }
        if ($BankStatement) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B07-S02'
            $phase = if ($Setup) { 'opening' } else { 'reconcile' }
            $bankLog = @(docker @run -v "$($private):ro" -e GRAFANA_QUALITY_USER -e GRAFANA_QUALITY_PASSWORD -e ERP_BANK_PILOT_CUSTOMER `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-bank-statement.mjs $phase 2>&1)
            $bankExit = $LASTEXITCODE
            Save-Record "bank-$phase-$stamp.log" (@("exit=$bankExit") + $bankLog)
            $bankLog | ForEach-Object { "$_" }
            if ($bankExit -ne 0) { throw "银行对账 $phase 退出 $bankExit" }
            if ($Setup) { Prepare-BankOpening $envs.ERP_BANK_PILOT_CUSTOMER }
            return
        }
        if ($ProjectLabor) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B09-S03'
            $laborLog = @(docker @run -v "$($private):ro" -e GRAFANA_QUALITY_USER -e GRAFANA_QUALITY_PASSWORD `
                'node:22-bookworm' node /source/scripts/fixtures/erp-business-project-labor.mjs 2>&1)
            $laborExit = $LASTEXITCODE
            Save-Record "project-labor-$stamp.log" (@("exit=$laborExit") + $laborLog)
            $laborLog | ForEach-Object { "$_" }
            if ($laborExit -ne 0) { throw "项目工时联验退出 $laborExit" }
            return
        }
        if ($ProjectPayment) {
            $phase = if ($Setup) { 'roles' } else { 'api' }
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B06-S03'
            if ($Setup) {
                $projectLog = @(docker @run -v "$($private):ro" -e 'ERP_PAYMENT_WORKFLOW_TOKEN' -e 'ERP_PAYMENT_PILOT_LEDGER_ID' `
                    'node:22-bookworm' node /source/scripts/fixtures/erp-business-payment-approval.mjs roles 2>&1)
            } else {
                $projectLog = @(docker @run -v "$($private):ro" -e 'GRAFANA_QUALITY_USER' -e 'GRAFANA_QUALITY_PASSWORD' `
                    -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                    'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-project-payment.mjs 2>&1)
            }
            $projectExit = $LASTEXITCODE
            Save-Record "project-payment-$phase-$stamp.log" (@("exit=$projectExit") + $projectLog)
            $projectLog | ForEach-Object { "$_" }
            if ($projectExit -ne 0) { throw "项目付款 $phase 退出 $projectExit" }
            if ($Setup) { Prepare-PaymentApprovalScopes }
            else { Invoke-ProjectPaymentReplay }
            return
        }
        if ($SupplierPayment) {
            $phase = if ($Setup) { 'roles' } else { 'quality' }
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B06-S02'
            if (!$SupplierPaymentResume) {
                $qualityLog = @(docker @run -v "$($private):ro" 'node:22-bookworm' `
                    node /source/scripts/fixtures/erp-business-receipt-quality.mjs $phase 2>&1)
                $qualityExit = $LASTEXITCODE
                Save-Record "quality-$phase-$stamp.log" (@("exit=$qualityExit") + $qualityLog)
                $qualityLog | ForEach-Object { "$_" }
                if ($qualityExit -ne 0) { throw "供应商付款的合格收货样本 $phase 退出 $qualityExit" }
            }
            if ($Setup) {
                $payLog = @(docker @run -v "$($private):ro" -e 'ERP_PAYMENT_WORKFLOW_TOKEN' -e 'ERP_PAYMENT_PILOT_LEDGER_ID' `
                    'node:22-bookworm' node /source/scripts/fixtures/erp-business-payment-approval.mjs roles 2>&1)
            } else {
                Resume-SupplierPaymentApproval
                $payLog = @(docker @run -v "$($private):ro" -e 'GRAFANA_QUALITY_USER' -e 'GRAFANA_QUALITY_PASSWORD' `
                    -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                    'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-supplier-payment.mjs 2>&1)
            }
            $payExit = $LASTEXITCODE
            Save-Record "supplier-payment-$phase-$stamp.log" (@("exit=$payExit") + $payLog)
            $payLog | ForEach-Object { "$_" }
            if ($payExit -ne 0) { throw "供应商付款 $phase 退出 $payExit" }
            if ($Setup) { Prepare-PaymentApprovalScopes }
            else { Invoke-SupplierPaymentReplay }
            return
        }
        if ($PaymentApproval) {
            $phase = if ($Setup) { 'roles' } else { 'approval' }
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B06-S01'
            $paymentLog = @(docker @run -v "$($private):ro" -e 'ERP_PAYMENT_WORKFLOW_TOKEN' -e 'ERP_PAYMENT_PILOT_LEDGER_ID' `
                -e 'GRAFANA_QUALITY_USER' -e 'GRAFANA_QUALITY_PASSWORD' `
                'node:22-bookworm' node /source/scripts/fixtures/erp-business-payment-approval.mjs $phase 2>&1)
            $paymentExit = $LASTEXITCODE
            Save-Record "payment-approval-$phase-$stamp.log" (@("exit=$paymentExit") + $paymentLog)
            $paymentLog | ForEach-Object { "$_" }
            if ($paymentExit -ne 0) { throw "固定付款审批 $phase 退出 $paymentExit" }
            if ($Setup) { Prepare-PaymentApprovalScopes }
            else { Test-PaymentApprovalOutbox }
            return
        }
        if ($AssetStocktake) {
            $phase = if ($Setup) { 'roles' } else { 'browser' }
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B11-S02'
            $assetLog = @(docker @run -v "$($private):ro" -e 'GRAFANA_PILOT_USER' -e 'GRAFANA_PILOT_PASSWORD' `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-asset-stocktake.mjs $phase 2>&1)
            $assetExit = $LASTEXITCODE
            Save-Record "asset-stocktake-$phase-$stamp.log" (@("exit=$assetExit") + $assetLog)
            $assetLog | ForEach-Object { "$_" }
            if ($assetExit -ne 0) { throw "资产盘点 $phase 退出 $assetExit" }
            return
        }
        if ($PurchaseReturns -and !$Setup) {
            $run[$run.Length - 1] = 'ERP_REPAIR_SCOPE=ERP-B04-S02'
            $returnLog = @(docker @run -v "$($private):ro" -e 'GRAFANA_QUALITY_USER' -e 'GRAFANA_QUALITY_PASSWORD' `
                -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-purchase-returns.mjs 2>&1)
            $returnExit = $LASTEXITCODE
            Save-Record "purchase-returns-$stamp.log" (@("exit=$returnExit") + $returnLog)
            $returnLog | ForEach-Object { "$_" }
            if ($returnExit -ne 0) { throw "采购退换货场景退出 $returnExit" }
            Invoke-PurchaseReturnReplay
            return
        }
        if ($ReceiptQuality -or $ManufacturingQuality -or $InvoiceRematch -or $PurchaseReturns -or $OpenSupply) {
            $phase = if ($Setup) { 'roles' } elseif ($ReceiptReleaseOnly) { 'quality-release' } else { 'quality' }
            $run[$run.Length - 1] = "ERP_REPAIR_SCOPE=ERP-$($businessStep.Replace('WP-', '').Replace('/', '-'))"
            if ($ReceiptOrdering) {
                $run += @('-e', "ERP_RECEIPT_ORDERING_WINDOW=$ReceiptOrderingWindowKey")
            }
            $qualityLog = @(docker @run -v "$($private):ro" -e 'GRAFANA_QUALITY_USER' -e 'GRAFANA_QUALITY_PASSWORD' `
                'node:22-bookworm' node /source/scripts/fixtures/erp-business-receipt-quality.mjs $phase 2>&1)
            $qualityExit = $LASTEXITCODE
            Save-Record "quality-$phase-$stamp.log" (@("exit=$qualityExit") + $qualityLog)
            $qualityLog | ForEach-Object { "$_" }
            if ($qualityExit -ne 0) { throw "独立质检 $phase 退出 $qualityExit" }
            if ($OpenSupply -and !$Setup) {
                $mrpLog = @(docker @run -v "$($private):ro" -e 'ERP_MRP_INTERNAL_TOKEN' `
                    -e 'GRAFANA_QUALITY_USER' -e 'GRAFANA_QUALITY_PASSWORD' `
                    'node:22-bookworm' node /source/scripts/fixtures/erp-business-open-supply.mjs 2>&1)
                $mrpExit = $LASTEXITCODE
                Save-Record "mrp-open-supply-$stamp.log" (@("exit=$mrpExit") + $mrpLog)
                $mrpLog | ForEach-Object { "$_" }
                if ($mrpExit -ne 0) { throw "MRP 采购在途场景退出 $mrpExit" }
            }
            if ($InvoiceRematch -and !$Setup) {
                $invoiceLog = @(docker @run -v "$($private):ro" -e 'GRAFANA_QUALITY_USER' -e 'GRAFANA_QUALITY_PASSWORD' `
                    -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' `
                    'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-business-invoice-rematch.mjs 2>&1)
                $invoiceExit = $LASTEXITCODE
                Save-Record "invoice-rematch-$stamp.log" (@("exit=$invoiceExit") + $invoiceLog)
                $invoiceLog | ForEach-Object { "$_" }
                if ($invoiceExit -ne 0) { throw "供应商账单差异验收退出 $invoiceExit" }
                $audit = Read-Sql (Get-ServiceContainer 'mysql') @'
SELECT i.id, i.voucher_id, i.match_revision_no, a.operator_user_id, a.approval_ref,
       a.prior_difference, a.match_result, r0.unit_price, r1.unit_price, quota.matched_qty,
       (SELECT COUNT(*) FROM omni_finance.fin_invoice_allocation allocation WHERE allocation.invoice_id = i.id),
       (SELECT COUNT(*) FROM omni_finance.fin_invoice_correction correction WHERE correction.invoice_id = i.id)
FROM omni_finance.fin_supplier_invoice i
JOIN omni_finance.fin_invoice_correction a ON a.invoice_id = i.id
JOIN omni_finance.fin_supplier_invoice_line r0 ON r0.invoice_id = i.id AND r0.match_revision_no = 0
JOIN omni_finance.fin_supplier_invoice_line r1 ON r1.invoice_id = i.id AND r1.match_revision_no = 1
JOIN omni_finance.fin_match_quota quota ON quota.tenant_id = i.tenant_id
     AND quota.ledger_id = i.ledger_id AND quota.po_line_id = r1.po_line_id
WHERE i.tenant_id = 1 AND i.invoice_no = 'ERP-B04-S01-NET';
'@
                Save-Record "invoice-rematch-audit-$stamp.tsv" @($audit)
                if (@($audit).Count -ne 1 -or $audit -notmatch '\tMATCHED\t100\.010000\t100\.000000\t6\.000000\t1\t1$') {
                    throw '采购三单匹配的更正版本或额度占用与预期不符'
                }
            }
            return
        }
        $apiExit = 0
        if ($Linked -or !$Browser) {
            $driver = if ($Linked) { 'erp-repair-linked.mjs' } else { 'erp-repair-pilot.mjs' }
            docker @run -v "$($private):ro" 'node:22-bookworm' node "/source/scripts/fixtures/$driver"
            $apiExit = $LASTEXITCODE
            if (!$Browser) { Require-Docker '同一试点账的受控 API' }
        }
        if ($Browser) {
            docker @run -e "ERP_REPAIR_BROWSER_AREAS=$BrowserAreas" -v $private -v 'omni-stack-tools_frontend-modules:/opt/omni/node_modules:ro' 'mcr.microsoft.com/playwright:v1.49.0-jammy' node /source/scripts/fixtures/erp-repair-browser.mjs
            Require-Docker '六域工作台的浏览器验收'
        }
        if ($apiExit -ne 0) { throw "受控联验 API 退出 $apiExit" }
    } finally {
        foreach ($name in $previous.Keys) { Restore-Variable $name $previous[$name] }
        docker compose @tools run --rm -T --entrypoint sh -v $private frontend -c 'rm -f "$1"' sh $tokenPath | Out-Null
    }
}

function Invoke-IssueRoundingApi($Model) {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $seed = @'
INSERT INTO omni_inventory.inv_stock_balance (
  tenant_id, legal_entity_code, warehouse_id, sku_code, available_qty, value, avg_cost
)
SELECT wh.tenant_id, wh.legal_entity_code, wh.id, sample.sku, sample.qty, sample.book_value, sample.unit_cost
FROM omni_inventory.inv_warehouse wh
CROSS JOIN (
  SELECT 'SKU-PILOT-001' AS sku, 3 AS qty, 100.00 AS book_value, 33.333333 AS unit_cost
  UNION ALL SELECT 'SKU-AVG-001', 1, 33.34, 33.330000
  UNION ALL SELECT 'SKU-RET-001', 1, 33.35, 33.330000
) sample
WHERE wh.tenant_id=1 AND wh.warehouse_code='WH-PILOT-01'
  AND NOT EXISTS (
    SELECT 1 FROM omni_inventory.inv_stock_balance existing
    WHERE existing.tenant_id=wh.tenant_id AND existing.warehouse_id=wh.id AND existing.sku_code=sample.sku
  );
SELECT sku_code, available_qty, value, avg_cost FROM omni_inventory.inv_stock_balance
WHERE tenant_id=1 AND sku_code IN ('SKU-PILOT-001','SKU-AVG-001','SKU-RET-001') ORDER BY sku_code;
'@
    $seeded = @(Read-Sql $mysql $seed)
    if ($seeded.Count -ne 3) { throw '归零出库隔离样本数量不符' }
    Save-Record "issue-fixture-$stamp.tsv" $seeded

    $grafana = $Model.services['grafana'].environment
    $values = [ordered]@{
        OMNI_INTERNAL_API_TOKEN = $Model.services['omni-inventory'].environment.OMNI_INTERNAL_API_TOKEN
        GRAFANA_PILOT_USER = $grafana.GF_SECURITY_ADMIN_USER
        GRAFANA_PILOT_PASSWORD = $grafana.GF_SECURITY_ADMIN_PASSWORD
        ERP_ROUNDING_SCOPE = 'ERP-B05-S01'
    }
    $envBefore = @{}
    try {
        $forward = foreach ($name in $values.Keys) {
            $envBefore[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
            Set-Item -LiteralPath "Env:\$name" -Value $values[$name]
            '-e'
            $name
        }
        $log = @(docker run --rm --network omni-stack_default @forward -v "$($root):/source:ro" -v $evidence `
            node:22-bookworm node /source/scripts/fixtures/erp-business-issue-rounding.mjs 2>&1)
        $code = $LASTEXITCODE
        Save-Record "issue-rounding-$stamp.log" (@("exit=$code") + $log)
        $log | ForEach-Object { "$_" }
        $audit = @(Read-Sql $mysql @'
SELECT source_domain,source_action_id,sku_code,issue_quantity,average_cost,expected_value,booked_value
FROM omni_inventory.inv_issue_valuation_exception WHERE tenant_id=1 AND source_action_id='ERP-B05-S01-EXCESS';
SELECT source_action_id,source_domain,posting_type,total_debit,total_credit,status
FROM omni_finance.fin_voucher WHERE tenant_id=1 AND source_action_id LIKE 'ERP-B05-S01-%' ORDER BY id;
'@)
        Save-Record "issue-audit-$stamp.tsv" $audit
        if ($code -ne 0) { throw "归零出库联验退出 $code" }
        if ($audit.Count -ne 4 -or $audit[0] -notmatch '\t33\.33\t33\.35$') {
            throw '归零出库估值异常或凭证的数据库证据不符'
        }
    } finally {
        foreach ($name in $envBefore.Keys) { Restore-Variable $name $envBefore[$name] }
    }
}

function Invoke-PurchaseReturnReplay {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $key = Read-Sql $mysql @'
SELECT request_id FROM omni_procurement.proc_purchase_return
WHERE tenant_id=1 AND reason='ERP-B04-S02-CLOSED-REPLACEMENT' AND status='CONFIRMED';
'@
    if (@($key).Count -ne 1 -or $key -notmatch '^UI-PRET-[0-9a-f]{32}$') {
        throw '仅可重放本轮浏览器确认的隔离换货动作'
    }
    $replay = @'
SET @original_key = (SELECT request_id FROM omni_procurement.proc_purchase_return
    WHERE tenant_id=1 AND reason='ERP-B04-S02-CLOSED-REPLACEMENT' AND status='CONFIRMED');

INSERT IGNORE INTO omni_procurement.sys_mq_message
    (msg_id, topic, binding_name, msg_key, payload, broker_type, status, retry_count, max_retry, next_retry_time, service_name, producer_trace_id, tenant_id)
SELECT 'ERP-B04-S02-C13-REPLAY', topic, binding_name, msg_key,
    JSON_SET(payload, '$.eventId', 'ERP-B04-S02-C13-REPLAY'), broker_type, 0, 0, 3, NULL, service_name, NULL, tenant_id
FROM omni_procurement.sys_mq_message WHERE tenant_id=1 AND status=1
    AND binding_name='procurement-warehouse-return-out-0'
    AND JSON_UNQUOTE(JSON_EXTRACT(payload, '$.payload.requestId'))=@original_key;

INSERT IGNORE INTO omni_inventory.sys_mq_message
    (msg_id, topic, binding_name, msg_key, payload, broker_type, status, retry_count, max_retry, next_retry_time, service_name, producer_trace_id, tenant_id)
SELECT 'ERP-B04-S02-C14-REPLAY', topic, binding_name, msg_key,
    JSON_SET(payload, '$.eventId', 'ERP-B04-S02-C14-REPLAY'), broker_type, 0, 0, 3, NULL, service_name, NULL, tenant_id
FROM omni_inventory.sys_mq_message WHERE tenant_id=1 AND status=1
    AND binding_name='inventory-supplier-return-out-0'
    AND JSON_UNQUOTE(JSON_EXTRACT(payload, '$.payload.requestId'))=@original_key;
'@
    $replay | docker exec -i $mysql sh -c $sqlCommand
    Require-Docker '隔离 C-13/C-14 原源动作重放'
    $auditSql = @'
SELECT ret.return_no, ret.request_id, ret.inventory_movement_id, ret.original_movement_id,
       ret.original_receipt_action_id, original.po_no, origin_line.line_no, closed_line.remaining_qty,
       replacement.po_no, replacement.status,
       (SELECT COUNT(*) FROM omni_procurement.proc_purchase_order WHERE tenant_id=1 AND replacement_return_id=ret.id),
       (SELECT COUNT(*) FROM omni_inventory.inv_stock_movement WHERE tenant_id=1
           AND movement_type='RETURN_OUT' AND source_action_id=ret.request_id),
       (SELECT COUNT(*) FROM omni_inventory.inv_inbox_event WHERE tenant_id=1
           AND event_id='ERP-B04-S02-C13-REPLAY' AND status='PROCESSED'),
       (SELECT COUNT(*) FROM omni_inventory.sys_mq_message WHERE tenant_id=1
           AND msg_id='ERP-B04-S02-C14-REPLAY' AND status=1)
FROM omni_procurement.proc_purchase_return ret
JOIN omni_procurement.proc_purchase_order original ON original.id=ret.po_id
JOIN omni_procurement.proc_purchase_order_line origin_line ON origin_line.id=ret.po_line_id
JOIN omni_procurement.proc_purchase_order_close_line closed_line ON closed_line.close_id=original.close_id
    AND closed_line.po_line_id=ret.po_line_id
JOIN omni_procurement.proc_purchase_order replacement ON replacement.replacement_return_id=ret.id
WHERE ret.tenant_id=1 AND ret.reason='ERP-B04-S02-CLOSED-REPLACEMENT' AND ret.status='CONFIRMED';
'@
    $procurement = Get-ServiceContainer 'omni-procurement'
    $end = (Get-Date).AddSeconds(120)
    do {
        $audit = Read-Sql $mysql $auditSql
        $received = @(docker logs --tail 1200 $procurement 2>&1 | Select-String -SimpleMatch "采购退货重复回执已复用，requestId=$key")
        if (@($audit).Count -eq 1 -and $audit -match '\tRECEIVED\t1\t1\t1\t1$' -and $received.Count) {
            Save-Record "purchase-returns-replay-$stamp.tsv" (@($audit) + @($received | ForEach-Object { $_.Line }))
            Write-Output 'C-13/C-14 重放已独立消费，库存移动与补货关系各一条'
            return
        }
        Start-Sleep -Seconds 3
    } while ((Get-Date) -lt $end)
    Save-Record "purchase-returns-replay-$stamp.tsv" @($audit)
    throw '未核实 C-13/C-14 重放的消费或源单唯一性'
}

function Invoke-PurchaseReturnCreditReplay {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $replay = @'
INSERT IGNORE INTO omni_inventory.sys_mq_message
    (msg_id, topic, binding_name, msg_key, payload, broker_type, status, retry_count, max_retry, next_retry_time, service_name, producer_trace_id, tenant_id)
SELECT 'ERP-B04-S03-C14-REPLAY', topic, binding_name, msg_key,
    JSON_SET(payload, '$.eventId', 'ERP-B04-S03-C14-REPLAY'), broker_type, 0, 0, 3, NULL, service_name, NULL, tenant_id
FROM omni_inventory.sys_mq_message WHERE tenant_id=1 AND status=1
    AND binding_name='inventory-supplier-return-out-0'
    AND JSON_UNQUOTE(JSON_EXTRACT(payload, '$.payload.requestId'))='ERP-B04-S03-RETURN'
    AND msg_id<>'ERP-B04-S03-C14-REPLAY';
'@
    $replay | docker exec -i $mysql sh -c $sqlCommand
    Require-Docker '在隔离卷重放已确认的 C-14'
    $audit = @'
SELECT cr.id, cr.invoice_id, cr.inventory_movement_id, cr.voucher_id, cr.quantity, cr.net_amount,
       cr.tax_amount, cr.gross_amount, ap.outstanding_amount, ap.credited_amount, quota.matched_qty,
       (SELECT COUNT(*) FROM omni_inventory.inv_stock_movement m WHERE m.tenant_id=1
           AND m.movement_type='RETURN_OUT' AND m.source_action_id='ERP-B04-S03-RETURN'),
       (SELECT COUNT(*) FROM omni_finance.fin_inbox_event alias_row WHERE alias_row.tenant_id=1
           AND alias_row.event_id='ERP-B04-S03-C14-REPLAY' AND alias_row.status='ALIAS'
           AND alias_row.canonical_inbox_id=source_row.id),
       (SELECT COUNT(*) FROM omni_finance.sys_mq_message message WHERE message.tenant_id=1
           AND message.binding_name='finance-posting-result-out-0' AND message.status=1
           AND JSON_UNQUOTE(JSON_EXTRACT(message.payload,'$.sourceActionId'))='ERP-B04-S03-RETURN'
           AND JSON_UNQUOTE(JSON_EXTRACT(message.payload,'$.status'))='POSTED'),
       (SELECT COUNT(*) FROM omni_finance.fin_voucher voucher WHERE voucher.tenant_id=1
           AND voucher.source_domain='PROCUREMENT_RETURN' AND voucher.posting_type='PURCHASE_RETURN'
           AND voucher.source_action_id='ERP-B04-S03-RETURN' AND voucher.deleted=0)
FROM omni_finance.fin_supplier_credit cr
JOIN omni_finance.fin_ap_balance ap ON ap.tenant_id=cr.tenant_id AND ap.ledger_id=cr.ledger_id AND ap.id=cr.ap_balance_id
JOIN omni_finance.fin_match_quota quota ON quota.tenant_id=cr.tenant_id AND quota.ledger_id=cr.ledger_id AND quota.po_line_id=cr.po_line_id
JOIN omni_finance.fin_inbox_event source_row ON source_row.tenant_id=cr.tenant_id AND source_row.ledger_id=cr.ledger_id
    AND source_row.voucher_id=cr.voucher_id AND source_row.status='POSTED'
JOIN omni_finance.fin_posting_exception resolved ON resolved.tenant_id=cr.tenant_id AND resolved.inbox_event_id=source_row.id
    AND resolved.resolved_voucher_id=cr.voucher_id AND resolved.status='RESOLVED'
WHERE cr.tenant_id=1 AND cr.return_action_id='ERP-B04-S03-RETURN';
'@
    $end = [DateTime]::UtcNow.AddSeconds(100)
    do {
        $rows = @(Read-Sql $mysql $audit)
        if ($rows.Count -eq 1 -and $rows[0] -match '^\d+\t\d+\t\d+\t\d+\t1\.000000\t100\.00\t13\.00\t113\.00\t565\.00\t113\.00\t5\.000000\t1\t1\t1\t1$') {
            Save-Record "purchase-return-credit-replay-$stamp.tsv" $rows
            return
        }
        Start-Sleep -Seconds 3
    } while ([DateTime]::UtcNow -lt $end)
    Save-Record "purchase-return-credit-replay-$stamp.tsv" $rows
    throw '未核实红字贷项、应付余额、匹配额度和 C-14 重放唯一性'
}

function Prepare-ProjectProfitFixture {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $setup = @'
INSERT INTO omni_finance.fin_rule_version
   (tenant_id,ledger_id,rule_code,version_no,effective_from,status,create_by)
SELECT ledger.tenant_id,ledger.id,'PROJECT-PROFIT-ACCRUAL',2,'2026-11-01','ACTIVE','ERP-B09-S02-FIXTURE-Q07-Q16'
FROM omni_finance.fin_ledger ledger
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND ledger.legal_entity_code='LE-PILOT-01'
  AND ledger.base_currency='CNY' AND ledger.status=1 AND ledger.deleted=0
  AND EXISTS (SELECT 1 FROM omni_finance.fin_supplier_credit WHERE tenant_id=1 AND return_action_id='ERP-B04-S03-RETURN')
  AND NOT EXISTS (SELECT 1 FROM omni_finance.fin_rule_version rule
    WHERE rule.tenant_id=ledger.tenant_id AND rule.ledger_id=ledger.id AND rule.rule_code='PROJECT-PROFIT-ACCRUAL');
SELECT r.ledger_id,r.version_no,r.effective_from,r.status,r.create_by FROM omni_finance.fin_rule_version r
JOIN omni_finance.fin_ledger ledger ON ledger.tenant_id=r.tenant_id AND ledger.id=r.ledger_id
WHERE r.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND ledger.legal_entity_code='LE-PILOT-01'
  AND r.rule_code='PROJECT-PROFIT-ACCRUAL' AND r.deleted=0;
'@
    $rows = @(Read-Sql $mysql $setup)
    if ($rows.Count -ne 1 -or $rows[0] -notmatch '^\d+\t2\t2026-11-01\tACTIVE\tERP-B09-S02-FIXTURE-Q07-Q16$') {
        throw '项目盈利只在包含原贷项的隔离账启用约定试点规则'
    }
    Save-Record "project-profit-rule-$stamp.tsv" $rows
}

function Prepare-OpenSupplyControls {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $seed = @'
START TRANSACTION;
INSERT INTO omni_procurement.proc_purchase_order
    (tenant_id, po_no, source_type, legal_entity_code, supplier_id, supplier_name_snapshot,
     title, total_amount, currency_code, status, expected_delivery_date, delivery_address,
     contact_name, contact_phone, owner_user_id, owner_unit_id, create_by)
SELECT sample.tenant_id, sample.po_no, 'DIRECT', sample.legal_entity_code, 1, 'MRP control',
       sample.po_no, sample.qty*100, 'CNY', sample.status, '2026-11-27', 'MRP control',
       'Fixture', '00000000000', 1, 100, 'erp-b11-mrp-fixture'
FROM (
    SELECT 1 AS tenant_id, 'B11-MRP-FOREIGN-ENTITY' AS po_no, 'LE-PILOT-02' AS legal_entity_code,
           17 AS qty, 'CONFIRMED' AS status
    UNION ALL SELECT 2, 'B11-MRP-FOREIGN-TENANT', 'LE-PILOT-01', 23, 'CONFIRMED'
    UNION ALL SELECT 1, 'B11-MRP-CLOSED', 'LE-PILOT-01', 29, 'CLOSED'
    UNION ALL SELECT 1, 'B11-MRP-OTHER-UNIT', 'LE-PILOT-01', 31, 'CONFIRMED'
) sample
WHERE NOT EXISTS (
    SELECT 1 FROM omni_procurement.proc_purchase_order existing
    WHERE existing.tenant_id = sample.tenant_id AND existing.po_no = sample.po_no
);
INSERT INTO omni_procurement.proc_purchase_order_line
    (tenant_id, po_id, line_no, material_id, material_code, material_name, category_code, unit,
     quantity, unit_price, total_price, create_by)
SELECT po.tenant_id, po.id, 1, 7000000 + po.id, sku.sku_code, sku.sku_name, 'LAPTOP',
       IF(po.po_no = 'B11-MRP-OTHER-UNIT', 'BOX', sku.base_unit),
       po.total_amount/100, 100, po.total_amount, 'erp-b11-mrp-fixture'
FROM omni_procurement.proc_purchase_order po
JOIN omni_master.md_sku sku ON sku.tenant_id = 1 AND sku.deleted = 0 AND sku.sku_code = 'SKU-PILOT-001'
WHERE po.create_by = 'erp-b11-mrp-fixture'
  AND NOT EXISTS (
      SELECT 1 FROM omni_procurement.proc_purchase_order_line line
      WHERE line.tenant_id = po.tenant_id AND line.po_id = po.id AND line.line_no = 1
  );
INSERT INTO omni_sales.sal_order
    (tenant_id, legal_entity_code, quote_id, opportunity_id, partner_id, order_no, status,
     currency_code, total_amount, confirm_request_id, create_by)
SELECT 1, 'LE-PILOT-02', 7000099, 1, 2, 'B11-MRP-FOREIGN-DEMAND', 'CONFIRMED',
       'CNY', 3700, 'B11-MRP-FOREIGN-DEMAND', 'erp-b11-mrp-fixture'
WHERE NOT EXISTS (
    SELECT 1 FROM omni_sales.sal_order existing
    WHERE existing.tenant_id = 1 AND existing.order_no = 'B11-MRP-FOREIGN-DEMAND'
);
INSERT INTO omni_sales.sal_order_line
    (tenant_id, order_id, line_no, sku_id, sku_code, sku_name, unit,
     quantity, unit_price, total_amount, create_by)
SELECT 1, so.id, 1, sku.id, sku.sku_code, sku.sku_name, sku.base_unit, 37, 100, 3700, 'erp-b11-mrp-fixture'
FROM omni_sales.sal_order so
JOIN omni_master.md_sku sku ON sku.tenant_id = 1 AND sku.deleted = 0 AND sku.sku_code = 'SKU-PILOT-001'
WHERE so.tenant_id = 1 AND so.order_no = 'B11-MRP-FOREIGN-DEMAND'
  AND NOT EXISTS (
      SELECT 1 FROM omni_sales.sal_order_line line
      WHERE line.tenant_id = so.tenant_id AND line.order_id = so.id AND line.line_no = 1
  );
COMMIT;
SELECT po.po_no, po.tenant_id, po.legal_entity_code, po.status, line.unit, line.quantity
FROM omni_procurement.proc_purchase_order po
JOIN omni_procurement.proc_purchase_order_line line ON line.tenant_id=po.tenant_id AND line.po_id=po.id
WHERE po.create_by='erp-b11-mrp-fixture' ORDER BY po.po_no;
'@
    $rows = @(Read-Sql $mysql $seed)
    if ($rows.Count -ne 4) { throw 'MRP 试点的四组采购对照数据不齐' }
    Save-Record "mrp-controls-$stamp.tsv" $rows
}

function Prepare-TaxPostingFixture {
    if (!$TaxPosting) { throw '试点税额科目只用于含税过账隔离验收' }
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $seed = @'
INSERT IGNORE INTO omni_finance.fin_account
    (tenant_id, ledger_id, account_code, account_name, account_type, status, version, deleted, create_by)
SELECT ledger.tenant_id, ledger.id, sample.account_code, sample.account_name, 'LIABILITY', 1, 0, 0, 'erp-b02-s03-isolated'
FROM omni_finance.fin_ledger ledger
CROSS JOIN (
    SELECT 'B02.VAT.IN' AS account_code, '进项税额（隔离验证）' AS account_name
    UNION ALL SELECT 'B02.VAT.OUT', '销项税额（隔离验证）'
) sample
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND ledger.legal_entity_code='LE-PILOT-01';
SELECT account.account_code, account.account_type, account.status, account.create_by
FROM omni_finance.fin_account account JOIN omni_finance.fin_ledger ledger ON ledger.id=account.ledger_id
WHERE account.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND account.deleted=0
  AND account.account_code IN ('B02.VAT.IN','B02.VAT.OUT')
ORDER BY account.account_code;
'@
    $rows = @(Read-Sql $mysql $seed)
    $expected = @("B02.VAT.IN`tLIABILITY`t1`terp-b02-s03-isolated", "B02.VAT.OUT`tLIABILITY`t1`terp-b02-s03-isolated")
    if (($rows -join [char]10) -cne ($expected -join [char]10)) { throw '试点专用税额科目与夹具不符' }
    Save-Record "tax-accounts-$stamp.tsv" $rows
}

function Prepare-PaidCreditAccount {
    if (!$PurchaseReturnCredit -or !$PaidCredit) { throw '供应商待收科目限本次贷项验收' }
    $null = Inspect-Volumes $pilotVolumes
    $seed = @'
INSERT IGNORE INTO omni_finance.fin_account
  (tenant_id, ledger_id, account_code, account_name, account_type, status, create_by)
SELECT ledger.tenant_id, ledger.id, 'B04.SUP.RECOVERY', '供应商待收（隔离验证）', 'ASSET', 1, 'erp-b04-s03-isolated'
FROM omni_finance.fin_ledger ledger
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND ledger.legal_entity_code='LE-PILOT-01'
  AND ledger.status=1 AND ledger.deleted=0 AND EXISTS (
    SELECT 1 FROM omni_finance.fin_payment payment
    WHERE payment.tenant_id=ledger.tenant_id AND payment.ledger_id=ledger.id AND payment.status='CONFIRMED'
      AND payment.reference_no='ERP-B02-S03-PILOT-PAY' AND payment.deleted=0);
SELECT account.account_code, account.account_type, account.status, account.create_by
FROM omni_finance.fin_account account JOIN omni_finance.fin_ledger ledger ON ledger.id=account.ledger_id
WHERE account.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND account.deleted=0
  AND account.account_code='B04.SUP.RECOVERY';
'@
    $row = Read-Sql (Get-ServiceContainer 'mysql') $seed
    if ($row -cne "B04.SUP.RECOVERY`tASSET`t1`terp-b04-s03-isolated") { throw '试点专用待收科目与夹具不符' }
    Save-Record "paid-credit-account-$stamp.tsv" @($row)
}

function Test-TaxPostingFootprint {
    if (!$TaxPosting) { throw '票据核销断言只用于含税过账隔离验收' }
    $null = Inspect-Volumes $pilotVolumes
    $sql = @'
SELECT 'purchase', COUNT(*), SUM(ap.original_amount), SUM(ap.paid_amount), SUM(ap.outstanding_amount)
FROM omni_finance.fin_tax_receipt receipt
JOIN omni_finance.fin_supplier_invoice invoice ON invoice.tenant_id=receipt.tenant_id
  AND invoice.ledger_id=receipt.ledger_id AND invoice.tax_receipt_id=receipt.id AND invoice.voucher_id=receipt.posting_voucher_id
JOIN omni_finance.fin_ap_balance ap ON ap.tenant_id=invoice.tenant_id AND ap.ledger_id=invoice.ledger_id AND ap.invoice_id=invoice.id
WHERE receipt.tenant_id=1 AND receipt.external_receipt_no='ERP-B02-S02-IN';
SELECT 'sale', COUNT(*), SUM(ar.original_amount), SUM(ar.received_amount), SUM(ar.outstanding_amount)
FROM omni_finance.fin_tax_receipt receipt
JOIN omni_finance.fin_ar_invoice invoice ON invoice.tenant_id=receipt.tenant_id
  AND invoice.ledger_id=receipt.ledger_id AND invoice.tax_receipt_id=receipt.id AND invoice.voucher_id=receipt.posting_voucher_id
JOIN omni_finance.fin_ar_balance ar ON ar.tenant_id=invoice.tenant_id AND ar.ledger_id=invoice.ledger_id AND ar.invoice_id=invoice.id
WHERE receipt.tenant_id=1 AND receipt.external_receipt_no='ERP-B02-S02-OUT';
SELECT 'collection', COUNT(*), SUM(allocation.amount)
FROM omni_finance.fin_receipt cash
JOIN omni_finance.fin_receipt_allocation allocation ON allocation.tenant_id=cash.tenant_id AND allocation.receipt_id=cash.id
JOIN omni_finance.fin_ar_balance ar ON ar.tenant_id=cash.tenant_id AND ar.ledger_id=cash.ledger_id AND ar.id=allocation.ar_balance_id
JOIN omni_finance.fin_ar_invoice invoice ON invoice.tenant_id=ar.tenant_id AND invoice.ledger_id=ar.ledger_id AND invoice.id=ar.invoice_id
JOIN omni_finance.fin_tax_receipt receipt ON receipt.id=invoice.tax_receipt_id AND receipt.tenant_id=invoice.tenant_id
WHERE cash.tenant_id=1 AND cash.request_id='ERP-B02-S03-RECEIVE' AND receipt.external_receipt_no='ERP-B02-S02-OUT';
SELECT 'multiple-orders', COUNT(DISTINCT invoice.po_id), COUNT(DISTINCT invoice.voucher_id), SUM(ap.original_amount)
FROM omni_finance.fin_tax_receipt receipt
JOIN omni_finance.fin_supplier_invoice invoice ON invoice.tenant_id=receipt.tenant_id
  AND invoice.ledger_id=receipt.ledger_id AND invoice.tax_receipt_id=receipt.id AND invoice.voucher_id=receipt.posting_voucher_id
JOIN omni_finance.fin_ap_balance ap ON ap.tenant_id=invoice.tenant_id AND ap.ledger_id=invoice.ledger_id AND ap.invoice_id=invoice.id
WHERE receipt.tenant_id=1 AND receipt.external_receipt_no='ERP-B02-S03-MULTI';
SELECT 'rejected', COUNT(*), COUNT(receipt.posting_voucher_id),
  SUM(EXISTS (SELECT 1 FROM omni_finance.fin_supplier_invoice ap WHERE ap.tenant_id=receipt.tenant_id AND ap.tax_receipt_id=receipt.id)),
  SUM(EXISTS (SELECT 1 FROM omni_finance.fin_ar_invoice ar WHERE ar.tenant_id=receipt.tenant_id AND ar.tax_receipt_id=receipt.id)),
  SUM(EXISTS (SELECT 1 FROM omni_finance.fin_voucher voucher WHERE voucher.tenant_id=receipt.tenant_id
    AND voucher.ledger_id=receipt.ledger_id AND voucher.source_domain='TAX_RECEIPT'
    AND voucher.source_action_id=CAST(receipt.id AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_unicode_ci))
FROM omni_finance.fin_tax_receipt receipt
WHERE receipt.tenant_id=1 AND receipt.external_receipt_no IN ('ERP-B02-S03-CLOSED','ERP-B02-S03-EXCESS');
SELECT 'outbox', COUNT(*), COUNT(DISTINCT JSON_UNQUOTE(JSON_EXTRACT(message.payload,'$.sourceActionId')))
FROM omni_finance.sys_mq_message message
JOIN omni_finance.fin_tax_receipt receipt ON receipt.tenant_id=message.tenant_id
 AND JSON_UNQUOTE(JSON_EXTRACT(message.payload,'$.sourceActionId'))=CAST(receipt.id AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_bin
WHERE message.tenant_id=1 AND message.binding_name='finance-posting-result-out-0'
 AND JSON_UNQUOTE(JSON_EXTRACT(message.payload,'$.sourceDomain'))='TAX_RECEIPT'
 AND JSON_UNQUOTE(JSON_EXTRACT(message.payload,'$.status'))='POSTED'
 AND receipt.external_receipt_no IN ('ERP-B02-S02-IN','ERP-B02-S02-OUT','ERP-B02-S03-MULTI');
'@
    $mysql = Get-ServiceContainer 'mysql'
    $rows = @($sql | docker exec -i $mysql sh -c $sqlCommand 2>&1)
    $queryExit = $LASTEXITCODE
    Save-Record "tax-posting-footprint-$stamp.tsv" $rows
    if ($queryExit -ne 0) {
        $rows | Where-Object { "$_" -match '^ERROR ' } | ForEach-Object { "$_" }
        throw "票据数据库核对退出 $queryExit"
    }
    $expected = @(
        "purchase`t1`t678.00`t678.00`t0.00", "sale`t1`t610.20`t610.20`t0.00", "collection`t1`t610.20",
        "multiple-orders`t2`t1`t226.00", "rejected`t2`t0`t0`t0`t0", "outbox`t3`t3"
    )
    if (($rows -join [char]10) -cne ($expected -join [char]10)) {
        throw '含税往来、拒绝后副作用或 C-05 Outbox 核对失败'
    }
    $log = @(docker compose @compose run --rm --no-deps -T -e DB_MIGRATOR_COMMAND=verify-seed omni-db-migrator 2>&1)
    $exit = $LASTEXITCODE
    Save-Record "tax-posting-verify-seed-$stamp.log" (@("exit=$exit") + $log)
    if ($exit -ne 0) { throw '已登记试点会计规则后的正式种子断言失败' }
}

function Prepare-PaymentApprovalScopes {
    $null = Inspect-Volumes $pilotVolumes
    $accountPrefix = if ($PayrollPayment) { 'erp_b10_pay' } else { 'erp_b06' }
    $sql = @'
INSERT IGNORE INTO omni_auth.sys_user_role_scope (tenant_id, user_id, role_id, unit_id, scope_mode, status)
SELECT u.tenant_id, u.id, r.id, org.id, 'SAME_UNIT', 1
FROM omni_auth.sys_user u
JOIN omni_auth.sys_user_role ur ON ur.user_id = u.id
JOIN omni_auth.sys_role r ON r.id = ur.role_id AND r.tenant_id = u.tenant_id
JOIN omni_auth.sys_org_unit org ON org.id = u.primary_unit_id AND org.tenant_id = u.tenant_id
WHERE u.tenant_id = 1 AND u.status = 1 AND r.role_code = 'ERP_PAYMENT_APPROVER' AND r.status = 1
  AND org.status = 1 AND (
    (u.username IN ('erp_b06_applicant', 'erp_b06_approver') AND org.id = 100)
    OR (u.username = 'erp_b06_outside' AND org.id = 200)
  );
SELECT u.username, scope.unit_id, scope.scope_mode, scope.status
FROM omni_auth.sys_user_role_scope scope
JOIN omni_auth.sys_user u ON u.id = scope.user_id AND u.tenant_id = scope.tenant_id
JOIN omni_auth.sys_role r ON r.id = scope.role_id AND r.tenant_id = scope.tenant_id
WHERE scope.tenant_id = 1 AND r.role_code = 'ERP_PAYMENT_APPROVER'
  AND u.username IN ('erp_b06_applicant', 'erp_b06_approver', 'erp_b06_outside')
ORDER BY u.username;
'@
    $rows = @(Read-Sql (Get-ServiceContainer 'mysql') ($sql.Replace('erp_b06', $accountPrefix)))
    $expected = @(
        "${accountPrefix}_applicant`t100`tSAME_UNIT`t1",
        "${accountPrefix}_approver`t100`tSAME_UNIT`t1",
        "${accountPrefix}_outside`t200`tSAME_UNIT`t1"
    )
    if (($rows -join [char]10) -cne ($expected -join [char]10)) {
        throw '仅允许在独立试点卷为已有的三个启用角色绑定核准组织'
    }
    Save-Record "payment-candidate-scopes-$stamp.tsv" $rows
    if ($ProjectPayment) {
        $projectSql = @'
INSERT IGNORE INTO omni_auth.sys_user_role_scope (tenant_id, user_id, role_id, unit_id, scope_mode, status)
SELECT u.tenant_id, u.id, r.id, u.primary_unit_id, 'SAME_UNIT', 1
FROM omni_auth.sys_user u
JOIN omni_auth.sys_user_role ur ON ur.user_id=u.id
JOIN omni_auth.sys_role r ON r.id=ur.role_id AND r.tenant_id=u.tenant_id
WHERE u.tenant_id=1 AND u.username='erp_b06_approver' AND u.status=1 AND u.primary_unit_id=100
  AND r.role_code='PROCUREMENT_MANAGER' AND r.status=1;
SELECT u.username, s.unit_id, s.scope_mode, s.status FROM omni_auth.sys_user_role_scope s
JOIN omni_auth.sys_user u ON u.id=s.user_id AND u.tenant_id=s.tenant_id
JOIN omni_auth.sys_role r ON r.id=s.role_id AND r.tenant_id=s.tenant_id
WHERE u.tenant_id=1 AND u.username='erp_b06_approver' AND s.unit_id=100 AND r.role_code='PROCUREMENT_MANAGER';
'@
        $projectScope = @(Read-Sql (Get-ServiceContainer 'mysql') $projectSql)
        if ($projectScope.Count -ne 1 -or $projectScope[0] -cne "erp_b06_approver`t100`tSAME_UNIT`t1") {
            throw '未核对隔离试点已有业务核准流程的候选人'
        }
        Save-Record "project-business-approval-scope-$stamp.tsv" $projectScope
    }
}

function Prepare-BankOpening([string]$PartnerId) {
    $null = Inspect-Volumes $pilotVolumes
    if (!$BankStatement -or $PartnerId -notmatch '^[1-9][0-9]*$') { throw '银行试点期初客户无效' }
    $sql = @"
INSERT IGNORE INTO omni_finance.fin_ar_invoice
    (tenant_id, ledger_id, legal_entity_code, invoice_no, partner_id, source_order_id, currency_code,
     invoice_date, status, total_amount, request_id, voucher_id, create_by, update_by)
SELECT voucher.tenant_id, voucher.ledger_id, voucher.legal_entity_code, 'ERP-B07-S02-AR-OPEN', $PartnerId,
       91700201, 'CNY', voucher.business_date, 'POSTED', 600.00, 'ERP-B07-S02-AR-OPEN', voucher.id,
       'erp-bank-isolated-fixture', 'erp-bank-isolated-fixture'
FROM omni_finance.fin_voucher voucher
JOIN omni_finance.fin_ledger ledger ON ledger.tenant_id=voucher.tenant_id AND ledger.id=voucher.ledger_id
WHERE voucher.tenant_id=1 AND voucher.legal_entity_code='LE-PILOT-01' AND ledger.ledger_code='LEDGER-PILOT-01'
  AND voucher.source_action_id='ERP-B07-S02-OPEN' AND voucher.posting_type='OPENING_BALANCE' AND voucher.status='POSTED';
INSERT IGNORE INTO omni_finance.fin_ar_balance
    (tenant_id, ledger_id, partner_id, currency_code, invoice_id, original_amount, received_amount,
     credited_amount, outstanding_amount, status, create_by, update_by)
SELECT tenant_id, ledger_id, partner_id, currency_code, id, 600.00, 0.00, 0.00, 600.00, 'OPEN',
       'erp-bank-isolated-fixture', 'erp-bank-isolated-fixture'
FROM omni_finance.fin_ar_invoice WHERE tenant_id=1 AND request_id='ERP-B07-S02-AR-OPEN' AND partner_id=$PartnerId;
SELECT invoice.invoice_no, invoice.voucher_id, balance.original_amount, balance.outstanding_amount, balance.status
FROM omni_finance.fin_ar_invoice invoice JOIN omni_finance.fin_ar_balance balance
  ON balance.tenant_id=invoice.tenant_id AND balance.invoice_id=invoice.id
WHERE invoice.tenant_id=1 AND invoice.request_id='ERP-B07-S02-AR-OPEN' AND balance.partner_id=$PartnerId;
"@
    $rows = @(Read-Sql (Get-ServiceContainer 'mysql') $sql)
    if ($rows.Count -ne 1 -or $rows[0] -notmatch '^ERP-B07-S02-AR-OPEN\t[0-9]+\t600\.00\t(?:600\.00\tOPEN|0\.00\tPAID)$') {
        throw '银行试点应收期初未关联已入账期初凭证'
    }
    Save-Record "bank-ar-opening-$stamp.tsv" $rows
}

function Get-PayrollRuleStatus {
    $null = Inspect-Volumes $pilotVolumes
    Read-Sql (Get-ServiceContainer 'mysql') @'
SELECT rule.status FROM omni_finance.fin_rule_version rule
JOIN omni_finance.fin_ledger ledger ON ledger.tenant_id=rule.tenant_id AND ledger.id=rule.ledger_id
WHERE rule.tenant_id=1 AND rule.rule_code='PAYROLL-PAYMENT-v2' AND rule.version_no=1 AND rule.deleted=0
  AND ledger.legal_entity_code='LE-PILOT-01' AND ledger.ledger_code='LEDGER-PILOT-01';
'@
}

function Enable-PayrollTrialRule {
    if ((Get-PayrollRuleStatus) -ne 'DRAFT') { throw '仅能启用已核对的隔离工资草案规则' }
    $changed = Read-Sql (Get-ServiceContainer 'mysql') @'
UPDATE omni_finance.fin_rule_version rule
JOIN omni_finance.fin_ledger ledger ON ledger.tenant_id=rule.tenant_id AND ledger.id=rule.ledger_id
SET rule.status='ACTIVE', rule.update_by='erp-b10-isolated-fixture'
WHERE rule.tenant_id=1 AND rule.rule_code='PAYROLL-PAYMENT-v2' AND rule.version_no=1 AND rule.deleted=0
  AND rule.status='DRAFT' AND ledger.legal_entity_code='LE-PILOT-01' AND ledger.ledger_code='LEDGER-PILOT-01';
SELECT ROW_COUNT();
'@
    if ($changed -ne '1' -or (Get-PayrollRuleStatus) -ne 'ACTIVE') { throw '隔离工资规则启用不一致' }
    Save-Record "payroll-rule-$stamp.tsv" @('PAYROLL-PAYMENT-v2:v1' + "`tDRAFT`tACTIVE`tLE-PILOT-01`tLEDGER-PILOT-01")
}

function Set-PayrollFixturePeriod([ValidateSet('OPEN','CLOSED')][string]$State) {
    $null = Inspect-Volumes $pilotVolumes
    $required = if ($State -eq 'OPEN') { 'CLOSED' } else { 'OPEN' }
    $result = Read-Sql (Get-ServiceContainer 'mysql') @"
UPDATE omni_finance.fin_period period JOIN omni_finance.fin_ledger ledger
  ON ledger.id=period.ledger_id AND ledger.tenant_id=period.tenant_id
SET period.status='$State'
WHERE ledger.tenant_id=1 AND ledger.legal_entity_code='LE-PILOT-01' AND ledger.ledger_code='LEDGER-PILOT-01'
  AND period.period_code='2026-11' AND period.status='$required'
  AND NOT EXISTS (SELECT 1 FROM omni_finance.fin_closing_batch closed
    WHERE closed.tenant_id=1 AND closed.ledger_id=ledger.id AND closed.period_id=period.id AND closed.status='CLOSED')
  AND EXISTS (SELECT 1 FROM omni_finance.fin_payroll_handoff batch
    WHERE batch.tenant_id=1 AND batch.ledger_id=ledger.id AND batch.batch_key='ERP-B10-S03-BATCH'
      AND batch.payment_status='APPROVED' AND batch.payment_voucher_id IS NULL);
SELECT ROW_COUNT();
"@
    if ($result -ne '1') { throw "无法变更工资隔离账期 $State" }
    Save-Record "payroll-test-period-$State-$stamp.tsv" @("ERP-B10-S03-BATCH|$State")
}

function Test-PayrollPaymentRecords {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $audit = @'
SELECT batch.batch_key, batch.payment_status, batch.total_amount, batch.approved_net_amount, batch.voucher_id,
       batch.payment_voucher_id, cash.id, cash.amount, cash.reference_no, approval.result, approval.decision_event_id
FROM omni_finance.fin_payroll_handoff batch
JOIN omni_finance.fin_payment_approval approval
  ON approval.tenant_id=batch.tenant_id AND approval.request_id=batch.workflow_request_id
JOIN omni_finance.fin_bank_outflow cash
  ON cash.tenant_id=batch.tenant_id AND cash.id=batch.bank_outflow_id AND cash.payment_id=batch.id
  AND cash.voucher_id=batch.payment_voucher_id AND cash.payment_source='PAYROLL_PAYMENT' AND cash.status='POSTED'
WHERE batch.tenant_id=1 AND batch.batch_key='ERP-B10-S03-BATCH';
SELECT COUNT(*) FROM omni_finance.fin_bank_outflow
WHERE tenant_id=1 AND payment_source='PAYROLL_PAYMENT' AND reference_no='ERP-B10-S03-BANK' AND status='POSTED';
SELECT COUNT(*) FROM omni_finance.fin_voucher
WHERE tenant_id=1 AND source_action_id IN ('PAYROLL:ERP-B10-S03-BATCH','PAYROLL:ERP-B10-S03-BATCH:PAY')
  AND posting_type IN ('PAYROLL','PAYROLL_PAYMENT') AND status='POSTED';
'@
    $rows = @(Read-Sql $mysql $audit)
    if ($rows.Count -ne 3 -or $rows[0] -notmatch '^ERP-B10-S03-BATCH\tCONFIRMED\t3000\.00\t3000\.00\t\d+\t\d+\t\d+\t3000\.00\tERP-B10-S03-BANK\tAPPROVED\t[0-9a-f-]{36}$' -or
        $rows[1] -ne '1' -or $rows[2] -ne '2') { throw '工资批次、审批、两张凭证或银行出账的关联不符' }
    Save-Record "payroll-payment-audit-$stamp.tsv" $rows
}

function Read-WorkflowOffsets([string]$Broker, [string]$Group) {
    $tool = 'exec sh "${ROCKETMQ_HOME:-/home/rocketmq/rocketmq-5.3.2}/bin/mqadmin" "$@"'
    $result = @(docker exec $Broker sh -c $tool sh consumerProgress -n rocketmq-namesrv:9876 -t workflow-domain-event -g $Group 2>&1)
    Require-Docker '读取审批回执消费进度'
    $queued = 0L
    $consumed = 0L
    $queues = @($result | ForEach-Object { "$_" } | Where-Object { $_ -match '^\s*workflow-domain-event\s+' })
    foreach ($row in $queues) {
        if ($row -notmatch '^\s*workflow-domain-event\s+\S+\s+\d+\s+(\d+)\s+(\d+)\s+\d+\s+') {
            throw '审批消费队列缺少明确的 Broker 与 Consumer 水位'
        }
        $queued += [long]$Matches[1]
        $consumed += [long]$Matches[2]
    }
    if ($queues.Count -eq 0) { throw '审批消费组尚无实际的工作流队列' }
    @{ Queued = $queued; Consumed = $consumed; Rows = $queues }
}

function Read-SupplierPaymentReceipt([string]$MySql) {
    Read-Sql $MySql @'
SELECT REPLACE(TO_BASE64(msg.payload), CHAR(10), '')
FROM omni_finance.fin_payment payment
JOIN omni_finance.fin_payment_approval approval
  ON approval.tenant_id=payment.tenant_id AND approval.request_id=payment.workflow_request_id
JOIN omni_workflow.wf_process_start_request started
  ON started.tenant_id=approval.tenant_id AND started.request_id=approval.request_id
  AND started.process_instance_id=approval.process_instance_id AND started.intent_hash=approval.snapshot_hash
JOIN omni_workflow.wf_process_instance_ext ext
  ON ext.tenant_id=started.tenant_id AND ext.process_instance_id=started.process_instance_id
  AND ext.completion_result='APPROVED'
JOIN omni_workflow.sys_mq_message msg
  ON msg.tenant_id=approval.tenant_id AND msg.binding_name='workflow-domain-out-0'
  AND msg.status=1
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.eventId'))=ext.completion_event_id
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.requestId'))=approval.request_id
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.snapshotHash'))=approval.snapshot_hash
WHERE payment.tenant_id=1 AND payment.request_id='ERP-B06-S02-PAYMENT'
  AND started.business_type='ERP_SUPPLIER_PAYMENT'
  AND ((payment.status IN ('PENDING_APPROVAL','START_FAILED') AND approval.result='PENDING')
    OR (payment.status='CONFIRMED' AND approval.result='APPROVED' AND ext.completion_event_id=approval.decision_event_id
      AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.actorUserId'))=CAST(approval.decision_user_id AS CHAR)));
'@
}

function Send-FixtureBrokerMessage([string]$Broker,
        [ValidateSet('workflow-domain-event', 'procurement-warehouse-receipt-event')][string]$Topic,
        [string]$EncodedPayload) {
    if ($EncodedPayload -notmatch '^[A-Za-z0-9+/]+=*$') { throw '隔离业务事件编码不符' }
    $sender = @'
set -eu
payload=$(tr -d '\r\n' | base64 -d)
exec sh "${ROCKETMQ_HOME:-/home/rocketmq/rocketmq-5.3.2}/bin/mqadmin" sendMessage -n rocketmq-namesrv:9876 -t "$1" -p "$payload"
'@
    $sent = @($EncodedPayload | docker exec -i $Broker sh -c ($sender -replace [string][char]13, '') sh $Topic 2>&1)
    Require-Docker "通过本机 RocketMQ 投递 $Topic 试点事件"
    if (!($sent -match 'SEND_OK')) { throw 'Broker 未确认隔离事件投递' }
    $sent
}

function Send-WorkflowReceipt([string]$Broker, [string[]]$Receipt) {
    if ($Receipt.Count -ne 1) { throw '隔离试点缺少唯一且与冻结快照一致的 Workflow 真实回执' }
    Send-FixtureBrokerMessage $Broker 'workflow-domain-event' $Receipt[0]
}

function Invoke-ReceiptOrdering {
    $null = Inspect-Volumes $pilotVolumes
    $withEvidence = @('-v', "$($evidence):ro")
    $checkpoint = docker compose @tools run --rm -T --entrypoint sh @withEvidence frontend `
        -c 'cat "$1/receipt-ordering-checkpoint.json"' sh $record
    Require-Docker '读取乱序试点原单'
    $receipt = ($checkpoint -join [char]10 | ConvertFrom-Json).steps.'receipt-release'
    $receiptId = $receipt.id
    $lineId = $receipt.lines[0].id
    if ($receiptId -notmatch '^[1-9]\d*$' -or $lineId -notmatch '^[1-9]\d*$' -or $receipt.lines.Count -ne 1) {
        throw '隔离乱序收货行标识不符'
    }
    $mysql = Get-ServiceContainer 'mysql'
    $source = @"
SELECT JSON_UNQUOTE(JSON_EXTRACT(m.payload,'$.eventType')), JSON_UNQUOTE(JSON_EXTRACT(m.payload,'$.eventId')),
       REPLACE(TO_BASE64(m.payload),CHAR(10),'')
FROM omni_procurement.sys_mq_message m
JOIN omni_procurement.proc_goods_receipt receipt ON receipt.tenant_id=m.tenant_id AND receipt.id=$receiptId
WHERE m.tenant_id=1 AND receipt.remark='ERP-B03-S01' AND receipt.deleted=0 AND m.status=0
  AND m.binding_name='procurement-warehouse-receipt-out-0'
  AND JSON_UNQUOTE(JSON_EXTRACT(m.payload,'$.payload.goodsReceiptId'))='$receiptId'
  AND JSON_UNQUOTE(JSON_EXTRACT(m.payload,'$.eventType')) IN (
    'procurement.warehouse-receipt.confirmed.v1','procurement.warehouse-receipt.quality-released.v1');
"@
    $rows = @(Read-Sql $mysql $source)
    $events = @{}
    foreach ($row in $rows) {
        $type, $eventId, $payload = $row -split '\t', 3
        if ($eventId -notmatch '^[a-fA-F0-9-]{36}$' -or $events.ContainsKey($type)) { throw '试点原仓储事件键不符' }
        $events[$type] = @{ Id = $eventId; Payload = $payload }
    }
    $arrival = $events['procurement.warehouse-receipt.confirmed.v1']
    $quality = $events['procurement.warehouse-receipt.quality-released.v1']
    if (!$arrival -or !$quality -or $rows.Count -ne 2) { throw '缺少同一原收货单的两条已隔离事件' }
    $broker = Get-ServiceContainer 'rocketmq-broker'
    $verify = @"
SELECT CONCAT_WS('|',i.id,i.status,i.receipt_payload IS NOT NULL,
  (SELECT COUNT(*) FROM omni_inventory.inv_stock_movement s
    WHERE s.tenant_id=i.tenant_id AND s.source_domain='PROCUREMENT' AND s.source_line_id='$lineId'))
FROM omni_inventory.inv_inbox_event i
WHERE i.tenant_id=1 AND i.consumer_name='inventory-warehouse-receipt' AND i.event_id='$($quality.Id)';
"@
    $state = Read-Sql $mysql $verify
    if (!$state) {
        Send-FixtureBrokerMessage $broker 'procurement-warehouse-receipt-event' $quality.Payload
        $deadline = [DateTime]::UtcNow.AddSeconds(90)
        do {
            $state = Read-Sql $mysql $verify
            if ($state) { break }
            Start-Sleep -Seconds 2
        } while ([DateTime]::UtcNow -lt $deadline)
    }
    if ($state -match '^\d+\|WAITING_RECEIPT\|1\|0$') {
        Save-Record "receipt-ordering-waiting.tsv" @("release=$($quality.Id)", "arrival=$($arrival.Id)", "line=$lineId", $state)
        Send-FixtureBrokerMessage $broker 'procurement-warehouse-receipt-event' $arrival.Payload
    } else {
        $waiting = @(docker compose @tools run --rm -T --entrypoint sh @withEvidence frontend `
            -c 'cat "$1/receipt-ordering-waiting.tsv"' sh $record)
        Require-Docker '读取前一次等待前置的证据'
        if ("release=$($quality.Id)" -cnotin $waiting -or "arrival=$($arrival.Id)" -cnotin $waiting -or
            $state -notmatch '^\d+\|(WAITING_RECEIPT\|1\|1|PROCESSED\|0\|2)$') {
            throw "隔离试点的放行等待状态无法核对 $state"
        }
    }
    $deadline = [DateTime]::UtcNow.AddSeconds(120)
    do {
        $state = Read-Sql $mysql $verify
        if ($state -match '^\d+\|PROCESSED\|0\|2$') { break }
        Start-Sleep -Seconds 2
    } while ([DateTime]::UtcNow -lt $deadline)
    if ($state -notmatch '^\d+\|PROCESSED\|0\|2$') { throw "原放行事件未自动接续 $state" }
    $jobCount = Read-Sql $mysql @'
SELECT CONCAT_WS('|',
  (SELECT COUNT(*) FROM xxl_job.xxl_job_group WHERE app_name='omni-inventory'),
  (SELECT COUNT(*) FROM xxl_job.xxl_job_info i JOIN xxl_job.xxl_job_group g ON g.id=i.job_group
   WHERE g.app_name='omni-inventory' AND i.executor_handler='warehouseReceiptRetryHandler'));
'@
    if ($jobCount -cne '1|1') { throw "Inventory 执行器组与接续任务数量不符 $jobCount" }
    $job = Read-Sql $mysql @'
SELECT CONCAT_WS('|',i.id,i.trigger_status,i.schedule_conf,COUNT(log.id))
FROM xxl_job.xxl_job_info i JOIN xxl_job.xxl_job_group g ON g.id=i.job_group
JOIN xxl_job.xxl_job_log log ON log.job_id=i.id AND log.trigger_code=200 AND log.handle_code=200
WHERE g.app_name='omni-inventory' AND i.executor_handler='warehouseReceiptRetryHandler'
GROUP BY i.id,i.trigger_status,i.schedule_conf;
'@
    if ($job -notmatch '^\d+\|1\|[^|]+\|[1-9]\d*$') { throw '未取得调度启用及成功执行回执' }
    Save-Record "receipt-ordering-recovered-$stamp.tsv" @(
        "release=$($quality.Id)", "arrival=$($arrival.Id)", "line=$lineId", $state, "jobCount=$jobCount", "job=$job")
    # 经过自动接续后再次投递，同键仍须只保留一条放行流水与凭证。
    Send-FixtureBrokerMessage $broker 'procurement-warehouse-receipt-event' $quality.Payload
}

function Resume-SupplierPaymentApproval {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $read = "SELECT status FROM omni_finance.fin_payment WHERE tenant_id=1 AND request_id='ERP-B06-S02-PAYMENT';"
    $status = @(Read-Sql $mysql $read)
    if ($status.Count -ne 1 -or $status[0] -notin @('PENDING_APPROVAL', 'START_FAILED')) { return }
    $receipt = @(Read-SupplierPaymentReceipt $mysql)
    if ($receipt.Count -eq 0) { return }
    $sent = @(Send-WorkflowReceipt (Get-ServiceContainer 'rocketmq-broker') $receipt)
    $end = (Get-Date).AddSeconds(45)
    do {
        $status = @(Read-Sql $mysql $read)
        if ($status.Count -eq 1 -and $status[0] -eq 'APPROVED') {
            Save-Record "supplier-payment-resumed-$stamp.tsv" $sent
            Write-Output '按原真实审批回执恢复同一笔待审批付款'
            return
        }
        Start-Sleep -Seconds 2
    } while ((Get-Date) -lt $end)
    throw '重投后付款批准状态仍未推进'
}

function Invoke-SupplierPaymentReplay {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $broker = Get-ServiceContainer 'rocketmq-broker'
    $receipt = @(Read-SupplierPaymentReceipt $mysql)
    $audit = @'
SELECT payment.id, payment.voucher_id, payment.bank_outflow_id, approval.request_id, approval.decision_event_id,
       payment.applicant_user_id, approval.decision_user_id, payment.cashier_user_id, payment.status,
       approval.result, ap.outstanding_amount,
       (SELECT COUNT(*) FROM omni_finance.fin_payment_allocation alloc WHERE alloc.tenant_id=payment.tenant_id AND alloc.payment_id=payment.id AND alloc.deleted=0),
       (SELECT COUNT(*) FROM omni_finance.fin_bank_outflow bank WHERE bank.tenant_id=payment.tenant_id AND bank.payment_id=payment.id AND bank.deleted=0),
       (SELECT COUNT(*) FROM omni_finance.fin_voucher voucher WHERE voucher.tenant_id=payment.tenant_id
           AND voucher.source_domain='SUPPLIER_PAYMENT' AND voucher.source_action_id=CONCAT('PAYMENT:',payment.payment_no))
FROM omni_finance.fin_payment payment
JOIN omni_finance.fin_payment_approval approval
  ON approval.tenant_id=payment.tenant_id AND approval.request_id=payment.workflow_request_id
JOIN omni_finance.fin_ap_balance ap ON ap.tenant_id=payment.tenant_id AND ap.invoice_id=payment.invoice_id
WHERE payment.tenant_id=1 AND payment.request_id='ERP-B06-S02-PAYMENT';
'@
    $before = @(Read-Sql $mysql $audit)
    if ($before.Count -ne 1 -or $before[0] -notmatch '\tCONFIRMED\tAPPROVED\t0\.00\t1\t1\t1$') {
        throw '付款核销、银行出账或凭证的前置核对不符'
    }
    $initial = Read-WorkflowOffsets $broker 'omni-finance-supplier-payment-workflow'
    if ($initial.Consumed -ne $initial.Queued) { throw '重放前付款审批消费组尚有积压' }
    $sent = @(Send-WorkflowReceipt $broker $receipt)
    $end = (Get-Date).AddSeconds(90)
    do {
        $current = Read-WorkflowOffsets $broker 'omni-finance-supplier-payment-workflow'
        if ($current.Consumed -gt $initial.Consumed -and $current.Consumed -eq $current.Queued) {
            $eventId = $before[0].Split([char]9)[4]
            $reuse = @(docker logs --tail 600 (Get-ServiceContainer 'omni-finance') 2>&1 | Where-Object {
                "$_" -like "*供应商付款已复用审批回执*eventId=$eventId*"
            })
            if ($reuse.Count) { break }
        }
        Start-Sleep -Seconds 3
    } while ((Get-Date) -lt $end)
    if ($current.Consumed -le $initial.Consumed -or $current.Consumed -ne $current.Queued -or !$reuse.Count) {
        throw '未观察到 Finance 消费原审批回执重投'
    }
    $after = @(Read-Sql $mysql $audit)
    if ($after.Count -ne 1 -or $after[0] -cne $before[0]) { throw '付款审批重投改变了已执行的业务结果' }
    Save-Record "supplier-payment-replay-$stamp.tsv" (@($before) + $initial.Rows + $sent + $current.Rows + $reuse + $after)
    Write-Output '真实 Workflow 审批回执重投已消费，付款、核销、出账和凭证与重投前一致'
}

function Invoke-ProjectPaymentReplay {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $broker = Get-ServiceContainer 'rocketmq-broker'
    $receiptQuery = @'
SELECT payment.document_type, ext.completion_event_id, REPLACE(TO_BASE64(msg.payload), CHAR(10), '')
FROM omni_finance.fin_project_payment payment
JOIN omni_finance.fin_payment_approval approval
  ON approval.tenant_id=payment.tenant_id AND approval.request_id=payment.workflow_request_id AND approval.result='APPROVED'
JOIN omni_workflow.wf_process_start_request request
  ON request.tenant_id=approval.tenant_id AND request.request_id=approval.request_id
  AND request.intent_hash=approval.snapshot_hash AND request.process_instance_id=approval.process_instance_id
JOIN omni_workflow.wf_process_instance_ext ext
  ON ext.tenant_id=request.tenant_id AND ext.process_instance_id=request.process_instance_id
  AND ext.completion_event_id=approval.decision_event_id AND ext.completion_result='APPROVED'
JOIN omni_workflow.sys_mq_message msg
  ON msg.tenant_id=approval.tenant_id AND msg.binding_name='workflow-domain-out-0' AND msg.status=1
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.eventId'))=ext.completion_event_id
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.requestId'))=approval.request_id
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.snapshotHash'))=approval.snapshot_hash
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.actorUserId'))=CAST(approval.decision_user_id AS CHAR)
WHERE payment.tenant_id=1 AND payment.status='CONFIRMED' AND request.business_type='ERP_PROJECT_PAYMENT'
  AND approval.action_id IN ('ERP-B06-S03-ADVANCE-APPROVAL','ERP-B06-S03-REIMBURSEMENT-APPROVAL')
ORDER BY payment.document_type;
'@
    $auditQuery = @'
SELECT p.document_type, p.document_id, p.id, p.project_id, p.amount, p.cash_voucher_id, p.bank_outflow_id,
       p.business_approval_ref, a.process_instance_id, a.decision_event_id, p.applicant_user_id, a.decision_user_id, p.cashier_user_id,
       CAST(p.write_off_amount AS CHAR), b.reference_no, b.amount,
       (SELECT COUNT(*) FROM omni_finance.fin_bank_outflow bank WHERE bank.tenant_id=p.tenant_id
          AND bank.payment_source='PROJECT_PAYMENT' AND bank.payment_id=p.id AND bank.deleted=0)
FROM omni_finance.fin_project_payment p
JOIN omni_finance.fin_payment_approval a ON a.tenant_id=p.tenant_id AND a.request_id=p.workflow_request_id AND a.result='APPROVED'
JOIN omni_finance.fin_bank_outflow b ON b.tenant_id=p.tenant_id AND b.id=p.bank_outflow_id
  AND b.payment_source='PROJECT_PAYMENT' AND b.payment_id=p.id AND b.voucher_id=p.cash_voucher_id AND b.deleted=0
WHERE p.tenant_id=1 AND p.status='CONFIRMED'
  AND a.action_id IN ('ERP-B06-S03-ADVANCE-APPROVAL','ERP-B06-S03-REIMBURSEMENT-APPROVAL')
ORDER BY p.document_type;
SELECT a.id, a.outstanding_amount, w.id, w.reimbursement_id, w.voucher_id, w.amount, cost.amount
FROM omni_finance.fin_advance a
JOIN omni_finance.fin_advance_write_off w ON w.tenant_id=a.tenant_id AND w.advance_id=a.id AND w.status='POSTED' AND w.deleted=0
JOIN omni_finance.fin_project_cost cost ON cost.tenant_id=a.tenant_id AND cost.project_id=a.project_id
  AND cost.source_type='REIMBURSEMENT' AND cost.source_action_id='ERP-B06-S03-REIMBURSEMENT' AND cost.voucher_id=w.voucher_id AND cost.deleted=0
WHERE a.tenant_id=1 AND a.source_action_id='ERP-B06-S03-ADVANCE' AND a.status='WRITTEN_OFF';
'@
    $receipts = @(Read-Sql $mysql $receiptQuery)
    $before = @(Read-Sql $mysql $auditQuery)
    if ($receipts.Count -ne 2 -or $before.Count -ne 3 -or
        $before[0] -notmatch '^PROJECT_ADVANCE\t.*\t300\.00\t1$' -or
        $before[1] -notmatch '^PROJECT_REIMBURSEMENT\t.*\t100\.00\t1$' -or
        $before[2] -notmatch '^\d+\t0\.00\t\d+\t\d+\t\d+\t300\.00\t400\.00$') {
        throw '项目付款缺少两条真实回执、两笔出账或一条 300.00 核销'
    }
    $group = 'omni-finance-project-workflow'
    $initial = Read-WorkflowOffsets $broker $group
    if ($initial.Consumed -ne $initial.Queued) { throw '重放前项目审批消费组尚有积压' }
    $eventIds = @()
    $results = foreach ($receipt in $receipts) {
        $type, $eventId, $payload = $receipt -split '\t', 3
        if ($type -notin @('PROJECT_ADVANCE', 'PROJECT_REIMBURSEMENT') -or $eventId -notmatch '^[a-fA-F0-9-]{36}$') {
            throw '项目审批来源类型或回执标识不符'
        }
        $eventIds += $eventId
        Send-WorkflowReceipt $broker @($payload)
    }
    $end = (Get-Date).AddSeconds(90)
    do {
        $offset = Read-WorkflowOffsets $broker $group
        if ($offset.Consumed -ge ($initial.Consumed + 2) -and $offset.Consumed -eq $offset.Queued) {
            $logs = @(docker logs --tail 800 (Get-ServiceContainer 'omni-finance') 2>&1)
            $reuse = @(foreach ($eventId in $eventIds) {
                $logs | Where-Object { "$_" -like "*项目付款已复用审批回执*eventId=$eventId*" } | Select-Object -Last 1
            })
            if ($reuse.Count -eq $eventIds.Count) { break }
        }
        Start-Sleep -Seconds 3
    } while ((Get-Date) -lt $end)
    if ($reuse.Count -ne $eventIds.Count) { throw '未观察到 Finance 消费两个原项目付款审批回执' }
    $after = @(Read-Sql $mysql $auditQuery)
    if (($before -join [char]10) -cne ($after -join [char]10)) { throw '真实项目审批重投改变了已执行结果' }
    Save-Record "project-payment-replay-$stamp.tsv" ($before + $initial.Rows + $results + $offset.Rows + $reuse + $after)
    Write-Output '真实项目审批回执已重投并消费，两笔出账和报销核销保持一致'
}

function Prepare-HrLeaveScopes {
    $null = Inspect-Volumes $pilotVolumes
    $sql = @'
INSERT IGNORE INTO omni_auth.sys_user_role_scope (tenant_id, user_id, role_id, unit_id, scope_mode, status)
SELECT u.tenant_id, u.id, r.id, ou.id, 'SAME_UNIT', 1
FROM omni_auth.sys_user u
JOIN omni_auth.sys_user_role ur ON ur.user_id=u.id
JOIN omni_auth.sys_role r ON r.id=ur.role_id AND r.tenant_id=u.tenant_id AND r.status=1
JOIN omni_auth.sys_org_unit ou ON ou.id=u.primary_unit_id AND ou.tenant_id=u.tenant_id AND ou.status=1
WHERE u.tenant_id=1 AND u.status=1 AND ou.id=100 AND (
     (u.username='erp_b10_manager' AND r.role_code IN ('ERP_LEAVE_MANAGER','PROCUREMENT_MANAGER'))
  OR (u.username='erp_b10_recused' AND r.role_code IN ('ERP_LEAVE_MANAGER','ERP_LEAVE_HR'))
  OR (u.username='erp_b10_hr' AND r.role_code='ERP_LEAVE_HR')
);
SELECT u.username, r.role_code, s.unit_id, s.scope_mode, s.status FROM omni_auth.sys_user_role_scope s
JOIN omni_auth.sys_user u ON u.id=s.user_id AND u.tenant_id=s.tenant_id
JOIN omni_auth.sys_role r ON r.id=s.role_id AND r.tenant_id=s.tenant_id
WHERE s.tenant_id=1 AND s.unit_id=100 AND u.username IN ('erp_b10_manager','erp_b10_recused','erp_b10_hr')
  AND r.role_code IN ('ERP_LEAVE_MANAGER','ERP_LEAVE_HR','PROCUREMENT_MANAGER') AND s.status=1
ORDER BY u.username, r.role_code;
'@
    $rows = @(Read-Sql (Get-ServiceContainer 'mysql') $sql)
    $expected = @(
        "erp_b10_hr`tERP_LEAVE_HR`t100`tSAME_UNIT`t1",
        "erp_b10_manager`tERP_LEAVE_MANAGER`t100`tSAME_UNIT`t1",
        "erp_b10_manager`tPROCUREMENT_MANAGER`t100`tSAME_UNIT`t1",
        "erp_b10_recused`tERP_LEAVE_HR`t100`tSAME_UNIT`t1",
        "erp_b10_recused`tERP_LEAVE_MANAGER`t100`tSAME_UNIT`t1"
    )
    if (($rows -join [char]10) -cne ($expected -join [char]10)) { throw '独立试点的休假职责或组织范围不符' }
    Save-Record "hr-leave-candidate-scopes-$stamp.tsv" $rows
}

function Prepare-HrLeaveRecovery {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $sql = @'
INSERT IGNORE INTO omni_hr.hr_leave_request
  (id, tenant_id, employee_id, leave_type, start_date, end_date, days, status,
   approval_ref, source_action_id, period, version, deleted, create_by, update_by)
SELECT 901000701, request.tenant_id, employee.id, 'ANNUAL', '2026-11-28', '2026-11-28', 1.00,
       'SUBMITTED', request.process_instance_id, 'ERP-B10-S01-LEGACY', '2026-11', 0, 0, 'erp-fixture', 'erp-fixture'
FROM omni_workflow.wf_process_start_request request
JOIN omni_workflow.wf_process_model_version model_version
  ON model_version.id=request.model_version_id AND model_version.tenant_id=request.tenant_id
JOIN omni_hr.hr_account_mapping mapping
  ON mapping.tenant_id=request.tenant_id AND mapping.user_id=request.start_user_id AND mapping.status='ACTIVE' AND mapping.deleted=0
JOIN omni_hr.hr_employee employee ON employee.id=mapping.employee_id AND employee.tenant_id=request.tenant_id
WHERE request.tenant_id=1 AND request.request_id='ERP-B10-S01-LEGACY' AND request.business_key='901000701'
  AND request.business_type='HR_LEAVE' AND request.status='STARTED' AND request.intent_hash IS NULL
  AND model_version.engine_process_key='procurement-approval' AND employee.employee_no='ERP-B10-EMPLOYEE';
SELECT l.id, l.approval_ref, l.approval_model_version_id IS NULL, l.status
FROM omni_hr.hr_leave_request l
WHERE l.tenant_id=1 AND l.id=901000701 AND l.source_action_id='ERP-B10-S01-LEGACY' AND l.deleted=0;
'@
    $legacy = @(Read-Sql $mysql $sql)
    if ($legacy.Count -ne 1 -or $legacy[0] -notmatch '^901000701\t[a-zA-Z0-9-]+\t1\t(SUBMITTED|APPROVED)$') {
        throw '旧采购审批版本的在途休假申请未建立'
    }
    Save-Record "hr-leave-legacy-$stamp.tsv" $legacy
    $waiting = @(Read-Sql $mysql @'
SELECT id, status, approval_start_error_code, COALESCE(approval_ref, '')
FROM omni_hr.hr_leave_request
WHERE tenant_id=1 AND source_action_id='ERP-B10-S01-WAITING' AND approval_organization_id=200 AND deleted=0;
'@)
    if ($waiting.Count -ne 1 -or $waiting[0] -notmatch '^\d+\t(SUBMITTED\t409\t|(SUBMITTED|APPROVED)\tNULL\t[0-9A-Za-z-]+)$') {
        throw '待分派原单缺少真实岗位缺位或恢复证据'
    }
    Save-Record "hr-leave-before-retry-$stamp.tsv" $waiting
    $grant = @(Read-Sql $mysql @'
INSERT IGNORE INTO omni_auth.sys_user_role_scope (tenant_id, user_id, role_id, unit_id, scope_mode, status)
SELECT u.tenant_id, u.id, r.id, ou.id, 'SAME_UNIT', 1
FROM omni_auth.sys_user u
JOIN omni_auth.sys_user_role ur ON ur.user_id=u.id
JOIN omni_auth.sys_role r ON r.id=ur.role_id AND r.tenant_id=u.tenant_id AND r.status=1
JOIN omni_auth.sys_org_unit ou ON ou.id=u.primary_unit_id AND ou.tenant_id=u.tenant_id AND ou.status=1
WHERE u.tenant_id=1 AND u.username='erp_b10_outside' AND u.status=1 AND ou.id=200 AND r.role_code='ERP_LEAVE_HR';
SELECT u.username, r.role_code, s.unit_id, s.scope_mode, s.status FROM omni_auth.sys_user_role_scope s
JOIN omni_auth.sys_user u ON u.id=s.user_id AND u.tenant_id=s.tenant_id
JOIN omni_auth.sys_role r ON r.id=s.role_id AND r.tenant_id=s.tenant_id
WHERE s.tenant_id=1 AND s.unit_id=200 AND u.username='erp_b10_outside' AND r.role_code='ERP_LEAVE_HR';
'@)
    if ($grant.Count -ne 1 -or $grant[0] -cne "erp_b10_outside`tERP_LEAVE_HR`t200`tSAME_UNIT`t1") {
        throw '试点恢复 HR 的授权组织不符'
    }
    Save-Record "hr-leave-recovery-scope-$stamp.tsv" $grant
}

function Invoke-HrLeaveReplay {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $broker = Get-ServiceContainer 'rocketmq-broker'
    $hr = Get-ServiceContainer 'omni-hr'
    $group = 'omni-hr-workflow'
    $receiptQuery = @'
SELECT l.approval_decision_event_id, REPLACE(TO_BASE64(msg.payload), CHAR(10), '')
FROM omni_hr.hr_leave_request l
JOIN omni_workflow.wf_process_start_request request
  ON request.tenant_id=l.tenant_id AND request.process_instance_id=l.approval_ref
  AND request.business_type='HR_LEAVE' AND request.business_key=CAST(l.id AS CHAR)
  AND request.model_version_id=l.approval_model_version_id
JOIN omni_workflow.sys_mq_message msg
  ON msg.tenant_id=l.tenant_id AND msg.binding_name='workflow-domain-out-0' AND msg.status=1
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.eventId'))=l.approval_decision_event_id
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.leaveApproval.snapshotHash'))=request.intent_hash
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.leaveApproval.actorUserId'))=CAST(l.approval_decision_user_id AS CHAR)
WHERE l.tenant_id=1 AND l.source_action_id='ERP-B10-S01-DIRECT' AND l.status='APPROVED' AND l.deleted=0;
'@
    $auditQuery = @'
SELECT l.id, l.employee_id, l.source_action_id, l.status, l.approval_ref, l.approval_model_version_id,
       l.approval_decision_user_id, l.approval_decision_event_id, b.used_days, b.total_days
FROM omni_hr.hr_leave_request l
JOIN omni_hr.hr_leave_balance b ON b.tenant_id=l.tenant_id AND b.employee_id=l.employee_id
  AND b.leave_type=l.leave_type AND b.balance_year=2026 AND b.deleted=0
WHERE l.tenant_id=1 AND l.deleted=0 AND l.source_action_id IN ('ERP-B10-S01-DIRECT','ERP-B10-S01-LEGACY')
ORDER BY l.source_action_id;
'@
    $receipts = @(Read-Sql $mysql $receiptQuery)
    $before = @(Read-Sql $mysql $auditQuery)
    if ($receipts.Count -ne 1 -or $before.Count -ne 2 -or
        $before[0] -notmatch '\tERP-B10-S01-DIRECT\tAPPROVED\t.*\t3\.00\t10\.00$' -or
        $before[1] -notmatch '\tERP-B10-S01-LEGACY\tAPPROVED\t.*\t3\.00\t10\.00$') {
        throw '试点缺少批准后的两版回执和预期休假余额'
    }
    $eventId, $payload = $receipts[0] -split '\t', 2
    $initial = Read-WorkflowOffsets $broker $group
    if ($initial.Consumed -ne $initial.Queued -or $eventId -notmatch '^[a-fA-F0-9-]{36}$') {
        throw '休假回执重放前的队列或事件标识不符'
    }
    $initialReplays = Read-HrLeaveReplayCount $hr
    $sent = @(Send-WorkflowReceipt $broker @($payload))
    $deadline = (Get-Date).AddSeconds(90)
    do {
        $current = Read-WorkflowOffsets $broker $group
        $replays = Read-HrLeaveReplayCount $hr
        if ($current.Consumed -gt $initial.Consumed -and $current.Consumed -eq $current.Queued -and $replays -gt $initialReplays) { break }
        Start-Sleep -Seconds 3
    } while ((Get-Date) -lt $deadline)
    if ($current.Consumed -le $initial.Consumed -or $current.Consumed -ne $current.Queued -or $replays -le $initialReplays) {
        throw '未观察到 HR 消费原休假回执重投'
    }
    $after = @(Read-Sql $mysql $auditQuery)
    if (($before -join [char]10) -cne ($after -join [char]10)) { throw '重投改变了休假状态或余额' }
    Save-Record "hr-leave-replay-$stamp.tsv" (@($before) + $initial.Rows + $sent + $current.Rows +
        @("hr_replayed_before=$initialReplays", "hr_replayed_after=$replays") + $after)
    Write-Output '真实休假回执已重放，确认余额、原单和审批结果一致'
}

function Read-HrLeaveReplayCount([string]$Container) {
    $values = @(docker exec $Container curl -fsS 'http://127.0.0.1:19914/actuator/prometheus' | ForEach-Object {
        if ($_ -match '^omni_hr_leave_workflow_total\{[^}]*result="replayed"[^}]*\}\s+([\d.]+)$') {
            [double]::Parse($Matches[1], [Globalization.CultureInfo]::InvariantCulture)
        }
    })
    Require-Docker '读取容器内 HR 回执重放指标'
    if ($values.Count -gt 1) { throw '预计只有一个 HR 回执重放计数' }
    if ($values.Count -eq 0) { return 0 }
    $values[0]
}

function Test-PaymentApprovalOutbox {
    $null = Inspect-Volumes $pilotVolumes
    $sql = @'
SELECT CONCAT_WS('|', sr.request_id, sr.process_instance_id, ext.completion_result,
       JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.actorUserId')),
       sr.intent_hash, JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.snapshotHash')),
       JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.requestId')),
       CAST(sr.model_version_id AS CHAR), JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.modelVersionId')),
       CAST(sr.start_user_id AS CHAR), JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.paymentApproval.applicantUserId')),
       ext.completion_event_id, JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.result')))
FROM omni_workflow.wf_process_start_request sr
JOIN omni_workflow.wf_process_instance_ext ext
  ON ext.tenant_id = sr.tenant_id AND ext.process_instance_id = sr.process_instance_id
JOIN omni_workflow.sys_mq_message msg
  ON msg.tenant_id = ext.tenant_id AND msg.topic = 'workflow-domain-out-0'
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.eventId')) = ext.completion_event_id
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.eventType')) = 'workflow.process.completed.v1'
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.producer')) = 'omni-workflow'
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.businessType')) = sr.business_type
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload, '$.businessKey')) = sr.business_key
WHERE sr.tenant_id = 1 AND sr.request_id LIKE 'ERP-B06-S01-%'
  AND sr.status = 'STARTED' AND ext.completion_result IS NOT NULL
ORDER BY sr.request_id;
'@
    $rows = @(Read-Sql (Get-ServiceContainer 'mysql') $sql)
    if ($rows.Count -ne 3) { throw "三种付款类型的回执数量为 $($rows.Count)" }
    $summary = docker compose @tools run --rm -T --entrypoint sh -v "$($evidence):ro" frontend -c 'cat "$1/approval-summary.json"' sh $record
    Require-Docker '读取试点付款审批运行摘要'
    $expected = ($summary -join [char]10 | ConvertFrom-Json).attempts
    $events = @{}
    foreach ($row in $rows) {
        $fields = $row.Split('|')
        if ($fields.Count -ne 13) { throw '付款回执事件字段不完整' }
        $attempt = $expected | Where-Object { $_.requestId -eq $fields[0] }
        if (!$attempt -or $attempt.processInstanceId -ne $fields[1] -or $attempt.result -ne $fields[2] -or
                $attempt.actorUserId -ne $fields[3] -or $attempt.hash -ne $fields[4] -or
                $fields[4] -ne $fields[5] -or $fields[0] -ne $fields[6] -or
                $fields[7] -ne $fields[8] -or $fields[9] -ne $fields[10] -or
                $fields[12] -ne $fields[2] -or $events.ContainsKey($fields[11])) {
            throw "付款回执和原快照不一致 $($fields[0])"
        }
        $events[$fields[11]] = $fields[0]
    }
    Save-Record "payment-approval-outbox-$stamp.tsv" $rows
    Write-Output '三种付款流程的原申请与真实 Outbox 回执已逐项核对'
}

function Resume-OrderProjectReceiptRelease([string]$MessageId) {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $criteria = @"
FROM omni_procurement.sys_mq_message m
JOIN omni_procurement.proc_goods_receipt receipt
  ON receipt.tenant_id=m.tenant_id
 AND CAST(receipt.id AS CHAR)=JSON_UNQUOTE(JSON_EXTRACT(m.payload, '$.payload.goodsReceiptId'))
WHERE m.tenant_id=1 AND m.msg_id='$MessageId' AND m.status=1
  AND receipt.remark='ERP-B09-S01' AND receipt.deleted=0
  AND JSON_UNQUOTE(JSON_EXTRACT(m.payload, '$.eventType'))='procurement.warehouse-receipt.quality-released.v1'
  AND (SELECT COUNT(*) FROM omni_procurement.proc_goods_receipt_line l
       JOIN omni_inventory.inv_stock_movement stock
         ON stock.tenant_id=l.tenant_id AND stock.source_action_id=CONCAT(l.id, ':RECEIPT')
        AND stock.movement_type='RECEIPT_PENDING'
       WHERE l.tenant_id=receipt.tenant_id AND l.goods_receipt_id=receipt.id AND l.deleted=0
         AND l.quality_status='PASS')=3
"@
    $eventId = Read-Sql $mysql "SELECT JSON_UNQUOTE(JSON_EXTRACT(m.payload, '$.eventId')) $criteria;"
    if ($eventId -notmatch '^[0-9a-f-]{36}$') { throw '找不到满足前置条件的试点放行消息' }
    $sql = @"
INSERT IGNORE INTO omni_procurement.sys_mq_message
  (msg_id, topic, binding_name, msg_key, payload, broker_type, status, retry_count, max_retry,
   next_retry_time, service_name, error_msg, tenant_id)
SELECT 'B09-S01-RECEIPT-RELEASE-RECOVERY', m.topic, m.binding_name, m.msg_key, m.payload, m.broker_type,
       0, 0, 3, NULL, m.service_name, NULL, m.tenant_id
$criteria
  AND NOT EXISTS (SELECT 1 FROM omni_inventory.inv_inbox_event
       WHERE tenant_id=1 AND event_id='$eventId' AND status='PROCESSED');
SELECT ROW_COUNT();
SELECT msg_id,status,JSON_UNQUOTE(JSON_EXTRACT(payload, '$.eventId'))
FROM omni_procurement.sys_mq_message
WHERE tenant_id=1 AND msg_id IN ('$MessageId','B09-S01-RECEIPT-RELEASE-RECOVERY');
"@
    $outcome = @(Read-Sql $mysql $sql)
    Save-Record "receipt-release-recovery-$stamp.tsv" $outcome
}

function Prepare-StocktakeFixture {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $state = @(Read-Sql $mysql @'
SELECT CONCAT_WS('|', version.status, DATE_FORMAT(version.effective_from, '%Y-%m-%d'))
FROM omni_finance.fin_rule_version version
JOIN omni_finance.fin_stocktake_account_rule rule ON rule.rule_version_id=version.id
JOIN omni_finance.fin_ledger ledger ON ledger.tenant_id=version.tenant_id AND ledger.id=version.ledger_id
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND version.rule_code='STOCKTAKE-PENDING-v1'
  AND version.version_no=1 AND rule.approval_ref='Q14-PILOT-IMPLEMENTATION-v1';
SELECT CONCAT_WS('|', period.period_code, period.status)
FROM omni_finance.fin_period period
JOIN omni_finance.fin_ledger ledger ON ledger.tenant_id=period.tenant_id AND ledger.id=period.ledger_id
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND period.period_code='2026-10';
'@)
    if ($state.Count -ne 2 -or $state[0] -notin @('DRAFT|2026-11-01', 'ACTIVE|2026-10-01') -or
        $state[1] -ne '2026-10|CLOSED') { throw '盘点隔离账簿规则或已关期状态与预期不同' }
    Save-Record "stocktake-rule-before-$stamp.tsv" $state
    $prepared = @(Read-Sql $mysql @'
UPDATE omni_finance.fin_rule_version version
JOIN omni_finance.fin_stocktake_account_rule rule ON rule.rule_version_id=version.id
JOIN omni_finance.fin_ledger ledger ON ledger.tenant_id=version.tenant_id AND ledger.id=version.ledger_id
SET version.status='ACTIVE', version.effective_from='2026-10-01', version.update_by='erp-b05-isolated-fixture'
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND version.rule_code='STOCKTAKE-PENDING-v1'
  AND version.version_no=1 AND version.status='DRAFT' AND rule.approval_ref='Q14-PILOT-IMPLEMENTATION-v1';
INSERT INTO omni_inventory.inv_stock_balance
  (tenant_id, legal_entity_code, warehouse_id, sku_code, available_qty, value, avg_cost)
SELECT wh.tenant_id, wh.legal_entity_code, wh.id, sample.sku, 5, 50.00, 10.000000
FROM omni_inventory.inv_warehouse wh
CROSS JOIN (SELECT 'SKU-PILOT-001' AS sku UNION ALL SELECT 'SKU-AVG-001') sample
WHERE wh.tenant_id=1 AND wh.warehouse_code='WH-PILOT-01'
  AND NOT EXISTS (SELECT 1 FROM omni_inventory.inv_stock_balance balance
    WHERE balance.tenant_id=wh.tenant_id AND balance.warehouse_id=wh.id AND balance.sku_code=sample.sku);
INSERT INTO omni_inventory.inv_batch
  (tenant_id, legal_entity_code, warehouse_id, sku_code, batch_no, quantity, value, source_action_id, create_by)
SELECT wh.tenant_id, wh.legal_entity_code, wh.id, 'SKU-PILOT-001', 'ERP-B05-S02-LOT', 1, 10.00,
       'ERP-B05-S02-LOT-OPEN', 'erp-b05-isolated-fixture'
FROM omni_inventory.inv_warehouse wh
WHERE wh.tenant_id=1 AND wh.warehouse_code='WH-PILOT-01'
  AND NOT EXISTS (SELECT 1 FROM omni_inventory.inv_batch batch
    WHERE batch.tenant_id=wh.tenant_id AND batch.source_action_id='ERP-B05-S02-LOT-OPEN');
SELECT sku_code, available_qty, value, avg_cost FROM omni_inventory.inv_stock_balance
WHERE tenant_id=1 AND sku_code IN ('SKU-PILOT-001','SKU-AVG-001') ORDER BY sku_code;
'@)
    if ($prepared.Count -ne 2) { throw '盘点隔离样本数量不符' }
    Save-Record "stocktake-opening-$stamp.tsv" $prepared
}

function Test-StocktakeEventReplay {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $published = @(Read-Sql $mysql @'
INSERT IGNORE INTO omni_inventory.sys_mq_message
  (msg_id, topic, binding_name, msg_key, payload, broker_type, status, retry_count, max_retry,
   next_retry_time, service_name, tenant_id)
SELECT CONCAT('B05-S02-C04-REPLAY-', expected.direction), m.topic, m.binding_name, m.msg_key,
       JSON_SET(m.payload, '$.eventId', expected.replay_id), m.broker_type, 0, 0, 3,
       NULL, m.service_name, m.tenant_id
FROM omni_inventory.sys_mq_message m
JOIN (
    SELECT 'GAIN' AS direction, 'b0502000-0000-4000-8000-000000000001' AS replay_id
    UNION ALL SELECT 'LOSS', 'b0502000-0000-4000-8000-000000000002'
) expected ON JSON_UNQUOTE(JSON_EXTRACT(m.payload, '$.sourceActionId'))=CONCAT('ERP-B05-S02-', expected.direction, ':ADJUST')
WHERE m.tenant_id=1 AND m.status=1 AND m.msg_id NOT LIKE 'B05-S02-C04-REPLAY-%'
  AND JSON_UNQUOTE(JSON_EXTRACT(m.payload, '$.postingContract'))='C-04-STOCKTAKE-v1';
SELECT COUNT(*) FROM omni_inventory.sys_mq_message
WHERE tenant_id=1 AND msg_id IN ('B05-S02-C04-REPLAY-GAIN','B05-S02-C04-REPLAY-LOSS');
'@)
    if ($published.Count -ne 1 -or $published[0] -ne '2') { throw '未找到可从原载荷重放的两条盘点消息' }
    $deadline = [DateTime]::UtcNow.AddSeconds(120)
    do {
        $aliases = @(Read-Sql $mysql @'
SELECT event_id, status, canonical_inbox_id
FROM omni_finance.fin_inbox_event
WHERE tenant_id=1 AND event_id IN ('b0502000-0000-4000-8000-000000000001','b0502000-0000-4000-8000-000000000002')
  AND status='ALIAS' AND canonical_inbox_id IS NOT NULL ORDER BY event_id;
'@)
        if ($aliases.Count -eq 2) { break }
        Start-Sleep -Seconds 3
    } while ([DateTime]::UtcNow -lt $deadline)
    if ($aliases.Count -ne 2) { throw '未收到两个真实 C-04 重放的规范收件回执' }
    $postings = @(Read-Sql $mysql @'
SELECT source_action_id, direction, amount, pending_amount, voucher_id, movement_id
FROM omni_finance.fin_stocktake_pending WHERE tenant_id=1 AND source_action_id IN
  ('ERP-B05-S02-GAIN:ADJUST','ERP-B05-S02-LOSS:ADJUST','ERP-B05-S02-LOCKED:ADJUST') ORDER BY source_action_id;
SELECT COUNT(*) FROM omni_finance.fin_voucher WHERE tenant_id=1 AND source_action_id IN
  ('ERP-B05-S02-GAIN:ADJUST','ERP-B05-S02-LOSS:ADJUST','ERP-B05-S02-LOCKED:ADJUST');
'@)
    if ($postings.Count -ne 3 -or $postings[2] -ne '2') { throw '重放后的盘点首证与子账数量不符' }
    $batches = @(Read-Sql $mysql @'
SELECT CONCAT_WS('|', status, quantity, value) FROM omni_inventory.inv_batch
WHERE tenant_id=1 AND source_action_id='ERP-B05-S02-LOT-OPEN';
'@)
    if ($batches.Count -ne 1 -or $batches[0] -ne 'CONSUMED|0.000000|0.00') { throw '指定盘亏批次的数量或余额未归零' }
    Save-Record "stocktake-replay-$stamp.tsv" ($aliases + $postings + $batches)
}

function Prepare-StocktakeResolutionFixture {
    Prepare-StocktakeFixture
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $query = @'
SELECT CONCAT_WS('|', rule.status, rule.effective_from)
FROM omni_finance.fin_rule_version rule JOIN omni_finance.fin_ledger ledger
  ON ledger.id=rule.ledger_id AND ledger.tenant_id=rule.tenant_id
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND rule.rule_code='STOCKTAKE-RESOLUTION-v1'
  AND rule.version_no=1 AND (SELECT COUNT(*) FROM omni_finance.fin_stocktake_resolution_rule reason
    WHERE reason.rule_version_id=rule.id AND reason.approval_ref='Q14-PILOT-RESOLUTION-v1')=2;
'@
    $before = @(Read-Sql $mysql $query)
    if ($before.Count -ne 1 -or $before[0] -notin @('DRAFT|2026-11-01','ACTIVE|2026-11-01')) {
        throw '盘点处置隔离规则或试点生效日不同'
    }
    $null = Read-Sql $mysql @'
UPDATE omni_finance.fin_rule_version rule JOIN omni_finance.fin_ledger ledger
  ON ledger.id=rule.ledger_id AND ledger.tenant_id=rule.tenant_id
SET rule.status='ACTIVE', rule.update_by='erp-b05-isolated-fixture'
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND rule.rule_code='STOCKTAKE-RESOLUTION-v1'
  AND rule.version_no=1 AND rule.effective_from='2026-11-01' AND rule.status='DRAFT';
'@
    $after = @(Read-Sql $mysql $query)
    if ($after.Count -ne 1 -or $after[0] -ne 'ACTIVE|2026-11-01') { throw '隔离处置规则未就绪' }
    Save-Record "stocktake-resolution-rule-$stamp.tsv" ($before + $after)
}

function Prepare-StocktakeApprovalScopes {
    $null = Inspect-Volumes $pilotVolumes
    $result = @(Read-Sql (Get-ServiceContainer 'mysql') @'
INSERT IGNORE INTO omni_auth.sys_user_role_scope (tenant_id, user_id, role_id, unit_id, scope_mode, status)
SELECT u.tenant_id, u.id, r.id, org.id, 'SAME_UNIT', 1
FROM omni_auth.sys_user u
JOIN omni_auth.sys_user_role ur ON ur.user_id=u.id
JOIN omni_auth.sys_role r ON r.id=ur.role_id AND r.tenant_id=u.tenant_id
JOIN omni_auth.sys_org_unit org ON org.id=u.primary_unit_id AND org.tenant_id=u.tenant_id
WHERE u.tenant_id=1 AND u.status=1 AND r.role_code='ERP_STOCKTAKE_APPROVER' AND r.status=1 AND org.status=1
  AND org.id=100 AND u.username IN ('erp_b05_res_applicant','erp_b05_res_approver','erp_b05_res_confirmer');
SELECT u.username, scope.unit_id, scope.scope_mode
FROM omni_auth.sys_user_role_scope scope
JOIN omni_auth.sys_user u ON u.id=scope.user_id AND u.tenant_id=scope.tenant_id
JOIN omni_auth.sys_role r ON r.id=scope.role_id AND r.tenant_id=scope.tenant_id
WHERE scope.tenant_id=1 AND r.role_code='ERP_STOCKTAKE_APPROVER' AND scope.status=1
  AND u.username IN ('erp_b05_res_applicant','erp_b05_res_approver','erp_b05_res_confirmer') ORDER BY u.username;
'@)
    if ($result.Count -ne 3 -or @($result | Where-Object { $_ -notmatch '\t100\tSAME_UNIT$' }).Count) {
        throw '盘点审批隔离岗位的组织绑定不符'
    }
    Save-Record "stocktake-resolution-candidates-$stamp.tsv" $result
}

function Set-StocktakeFixturePeriod([ValidateSet('OPEN','CLOSED')][string]$State) {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $required = if ($State -eq 'OPEN') { 'CLOSED' } else { 'OPEN' }
    $result = @(Read-Sql $mysql @"
UPDATE omni_finance.fin_period period JOIN omni_finance.fin_ledger ledger
  ON ledger.id=period.ledger_id AND ledger.tenant_id=period.tenant_id
SET period.status='$State'
WHERE ledger.tenant_id=1 AND ledger.ledger_code='LEDGER-PILOT-01' AND period.period_code='2026-11'
  AND period.status='$required'
  AND NOT EXISTS (SELECT 1 FROM omni_finance.fin_closing_batch closed
    WHERE closed.tenant_id=1 AND closed.ledger_id=ledger.id AND closed.period_id=period.id AND closed.status='CLOSED')
  AND EXISTS (
    SELECT 1 FROM omni_finance.fin_stocktake_resolution review
    WHERE review.tenant_id=1 AND review.ledger_id=ledger.id AND review.action_id='ERP-B05-S03-LOCK'
      AND review.status IN ('IN_REVIEW','POSTING_FAILED')
  );
SELECT ROW_COUNT();
"@)
    if ($result.Count -ne 1 -or $result[0] -ne '1') { throw "无法变更隔离试点的锁期条件至 $State" }
    Save-Record "stocktake-resolution-test-period-$State-$stamp.tsv" @("ERP-B05-S03-LOCK|$State")
}

function Invoke-StocktakeResolutionReplay {
    $null = Inspect-Volumes $pilotVolumes
    $mysql = Get-ServiceContainer 'mysql'
    $broker = Get-ServiceContainer 'rocketmq-broker'
    $group = 'omni-finance-stocktake-resolution-workflow'
    $receipts = @(Read-Sql $mysql @'
SELECT review.event_id, REPLACE(TO_BASE64(msg.payload), CHAR(10), '')
FROM omni_finance.fin_stocktake_resolution review
JOIN omni_finance.fin_stocktake_pending pending ON pending.tenant_id=review.tenant_id AND pending.id=review.pending_id
JOIN omni_workflow.wf_process_start_request started ON started.tenant_id=review.tenant_id
  AND started.request_id=review.request_id AND started.intent_hash=review.intent_hash
  AND started.process_instance_id=review.process_instance_id AND started.model_version_id=review.model_version_id
JOIN omni_workflow.sys_mq_message msg ON msg.tenant_id=review.tenant_id
  AND msg.binding_name='workflow-domain-out-0' AND msg.status=1
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload,'$.eventId'))=review.event_id
  AND JSON_UNQUOTE(JSON_EXTRACT(msg.payload,'$.stocktakeResolution.snapshotHash'))=review.intent_hash
WHERE review.tenant_id=1 AND review.status='POSTED'
  AND pending.source_document_id IN ('ERP-B05-S03-GAIN','ERP-B05-S03-LOSS')
ORDER BY pending.source_document_id;
'@)
    if ($receipts.Count -ne 2) { throw '缺少可重放的两条真实盘点审批回执' }
    $audit = @'
SELECT pending.source_document_id, review.status, review.event_id, pending.pending_amount, pending.voucher_id, review.voucher_id
FROM omni_finance.fin_stocktake_resolution review
JOIN omni_finance.fin_stocktake_pending pending ON pending.tenant_id=review.tenant_id AND pending.id=review.pending_id
WHERE review.tenant_id=1 AND pending.source_document_id IN ('ERP-B05-S03-GAIN','ERP-B05-S03-LOSS','ERP-B05-S03-OPEN')
ORDER BY pending.source_document_id, review.id;
SELECT COUNT(*) FROM omni_finance.fin_voucher WHERE tenant_id=1 AND posting_type='STOCKTAKE_RESOLUTION';
'@
    $before = @(Read-Sql $mysql $audit)
    if ($before.Count -lt 6 -or $before[-1] -ne '2') { throw '盘点处置次证或审批状态不符合预期' }
    $initial = Read-WorkflowOffsets $broker $group
    if ($initial.Consumed -ne $initial.Queued) { throw '盘点处置审批先消费到已知位置再重放' }
    $payloads = @($receipts | ForEach-Object { ($_ -split '\t', 2)[1] })
    $sent = @(foreach ($payload in $payloads) { Send-WorkflowReceipt $broker @($payload) })
    $deadline = [DateTime]::UtcNow.AddSeconds(90)
    do {
        $current = Read-WorkflowOffsets $broker $group
        if ($current.Consumed -ge ($initial.Consumed + $receipts.Count) -and $current.Consumed -eq $current.Queued) { break }
        Start-Sleep -Seconds 3
    } while ([DateTime]::UtcNow -lt $deadline)
    $after = @(Read-Sql $mysql $audit)
    if ($current.Consumed -lt ($initial.Consumed + $receipts.Count) -or $current.Consumed -ne $current.Queued -or
        ($before -join [char]10) -cne ($after -join [char]10)) { throw '重放后收件水位、子账或次证不符' }
    Save-Record "stocktake-resolution-replay-$stamp.tsv" ($before + $initial.Rows + $sent + $current.Rows + $after)
}

function Test-BusinessPilot($Model, $Candidate) {
    $running = @(docker compose @compose ps --status running --format '{{.Service}}')
    Require-Docker '记录验收前的运行服务'
    if (($running -join ',') -ne 'mysql') {
        throw '原库迁移上线前仅在其他服务已停止的窗口验收，以便原样恢复运行集合'
    }
    if (!$ClosingSnapshot) {
        docker volume inspect $pilotVolumes.mysql --format '{{.Name}}' | Out-Null
        Require-Docker '读取已完成迁移的业务验收卷'
    }
    $before = @(Inspect-Volumes $originalVolumes -AllowStopped)
    $fingerprint = Read-ClosedFingerprint (Get-ServiceContainer 'mysql')
    Save-Record "before-window-$stamp.tsv" (@("head=$(git rev-parse HEAD)", "closed=$fingerprint") + $before)
    $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-workflow', 'omni-srm', 'omni-master', 'omni-finance',
        'omni-procurement', 'omni-asset', 'omni-inventory', 'omni-frontend')
    if ($IssueRounding) {
        $services = @('omni-auth', 'omni-base', 'omni-master', 'omni-inventory', 'omni-finance')
    } elseif ($StocktakePending) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-inventory', 'omni-finance', 'omni-frontend')
    } elseif ($StocktakeResolutionReplayOnly) {
        $services = @('omni-finance')
    } elseif ($StocktakeResolution) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-workflow',
            'omni-inventory', 'omni-finance', 'omni-manufacturing', 'omni-frontend')
    } elseif ($ManufacturingCostBaseline -or $ManufacturingOperationCost -or $ManufacturingCostCompletion -or $ManufacturingCloseReview -or $ManufacturingCloseExecute -or $ClosingRecovery) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master',
            'omni-inventory', 'omni-finance', 'omni-manufacturing', 'omni-frontend')
    } elseif ($SimulatedTax -or $SimulatedBank) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-finance', 'omni-frontend')
    } elseif ($SimulatedPayroll) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-hr', 'omni-finance', 'omni-frontend')
    } elseif ($ReleaseRehearsal) {
        $services = $apps
    } elseif ($ClosingSnapshot) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-inventory', 'omni-finance',
            'omni-manufacturing', 'omni-frontend')
    } elseif ($FinancialStatements) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-sales',
            'omni-inventory', 'omni-finance', 'omni-manufacturing', 'omni-frontend')
    } elseif ($ManufacturingQuality) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master',
            'omni-inventory', 'omni-finance', 'omni-manufacturing', 'omni-frontend')
    } elseif ($AssetStocktake) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-workflow',
            'omni-finance', 'omni-asset', 'omni-frontend')
    } elseif ($InventoryOpening) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master',
            'omni-inventory', 'omni-finance', 'omni-frontend')
    } elseif ($SubledgerOpening) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-srm', 'omni-workflow',
            'omni-inventory', 'omni-finance', 'omni-frontend')
    } elseif ($OrderOpening) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-srm',
            'omni-inventory', 'omni-finance', 'omni-procurement', 'omni-sales', 'omni-frontend')
    } elseif ($AssetOpening) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-finance', 'omni-asset', 'omni-frontend')
    } elseif ($OpeningCutover) {
        $services = @('omni-auth', 'omni-base', 'omni-master', 'omni-srm', 'omni-asset', 'omni-inventory',
            'omni-finance', 'omni-procurement', 'omni-sales', 'omni-gateway', 'omni-frontend')
    } elseif ($OpenSupply) {
        $services = @($services | Where-Object { $_ -ne 'omni-asset' }) + @('omni-crm', 'omni-sales', 'omni-manufacturing')
    } elseif ($PaymentApproval) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-workflow', 'omni-frontend')
    } elseif ($BankStatement -or $TaxReconciliation) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-finance', 'omni-frontend')
    } elseif ($TradeLedger) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-workflow', 'omni-finance',
            'omni-procurement', 'omni-inventory', 'omni-sales', 'omni-manufacturing', 'omni-frontend')
    } elseif ($ProjectPayment -or $ProjectLabor) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-workflow', 'omni-project', 'omni-finance', 'omni-frontend')
    } elseif ($PayrollPayment) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-workflow', 'omni-finance', 'omni-hr', 'omni-frontend')
    } elseif ($HrLeaveApproval) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-workflow', 'omni-hr', 'omni-frontend')
    } elseif ($PayrollInput) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-hr', 'omni-frontend')
    } elseif ($OrderProjects -or $TaxReceipt -or $TaxPosting -or $PurchaseReturnCredit -or $ProjectProfit) {
        $services = @($services | Where-Object { $_ -ne 'omni-asset' }) + @('omni-crm', 'omni-sales', 'omni-project')
    } elseif ($SupplierPaymentResume) {
        $services = @('omni-auth', 'omni-base', 'omni-gateway', 'omni-master', 'omni-workflow', 'omni-finance', 'omni-frontend')
    } elseif ($InvoiceRematch -or $PurchaseReturns -or $SupplierPayment) {
        $services = $services | Where-Object { $_ -ne 'omni-asset' }
    }
    if ($ClosingSnapshot -or $ClosingRecovery -or $ManufacturingCloseReview -or $ManufacturingCloseExecute -or $SubledgerOpening -or
        $PurchaseReturnCredit -or ($StocktakeResolution -and !$StocktakeResolutionReplayOnly)) {
        $services = @($services + @('omni-procurement', 'omni-sales') | Select-Object -Unique)
    }
    $observers = @()
    if (!$StocktakeResolutionReplayOnly) { $observers = @('otel-collector', 'tempo', 'loki', 'prometheus', 'grafana') }
    if ($StocktakeResolution -and !$StocktakeResolutionReplayOnly) { $observers += 'alloy' }
    if ($ManufacturingOperationCost) { $observers += 'alloy' }
    if ($ManufacturingCostCompletion) { $observers += 'alloy' }
    if ($PayrollPayment) { $observers += 'alloy' }
    if ($PayrollInput) { $observers += 'alloy' }
    if ($TaxReceipt -or $TaxPosting -or $TaxReconciliation -or $PurchaseReturnCredit -or $ProjectProfit) { $observers += 'alloy' }
    if ($BankStatement) { $observers += 'alloy' }
    $windowStart = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    try {
        Start-Services @('rocketmq-namesrv')
        $pilot = @(Switch-Infra $pilotVolumes)
        if ($ClosingSnapshot) { Prepare-PilotPeriod }
        $pending = Invoke-MigrationStatus 'before-business-status' $Candidate
        if ($historicalClose) {
            $mysql = Get-ServiceContainer 'mysql'
            $closed = Read-Sql $mysql @'
SELECT COUNT(*) FROM omni_finance.fin_closing_batch
WHERE tenant_id=1 AND period_code='2026-09' AND status='CLOSED'
  AND id=2123659023320363009 AND closing_voucher_id=2123659024377327618;
'@
            if ($closed -ne '1') { throw '缺少 R10 原关账试点凭证' }
            if ($pending -gt 0) {
                if ($RestorePilotBackup) { throw '先完成源隔离卷的候选版本升级，再做同版本恢复演练' }
                $closedBeforeMigration = Read-ClosedFingerprint $mysql
                $migrationLabel = if ($ReleaseRehearsal) { 'release-rehearsal' } else { 'financial-statements' }
                Invoke-FormalMigration "$migrationLabel-pilot-migrate" $Candidate
                if ((Invoke-MigrationStatus "$migrationLabel-after-migration" $Candidate) -ne 0 -or
                    (Read-ClosedFingerprint $mysql) -ne $closedBeforeMigration) { throw '历史关账试点迁移校验失败' }
            }
        } elseif ($pending -ne 0) { throw '业务验收卷仍有待变更' }
        if ($RestorePilotBackup) {
            $targets = [ordered]@{}
            foreach ($item in $volumes.GetEnumerator()) {
                $targets[$item.Key] = "omni-stack_erp-business-wp-b12-s03-restore-$stamp-$($item.Value.Name)"
            }
            $pilot = @(Restore-PilotDatabase $targets $Candidate)
            $pilotVolumes = $targets
            Write-Output "隔离备份的数据库与迁移历史已恢复，记录 $record/backup-restore-$stamp.tsv"
        }
        if ($PaymentApprovalEvidenceOnly) {
            Test-PaymentApprovalOutbox
            return
        }
        if ($TaxPostingEvidenceOnly) {
            Test-TaxPostingFootprint
            return
        }
        if (!$historicalClose -and !$ClosingSnapshot -and !$ManufacturingCloseExecute) {
            $period = Read-Sql (Get-ServiceContainer 'mysql') "SELECT status FROM omni_finance.fin_period WHERE tenant_id=1 AND period_code='2026-11';"
            if ($period -ne 'OPEN') { throw '联验需要独立试点的 2026-11 开放期' }
        }
        if ($ReceiptQuality -or $InvoiceRematch -or $PurchaseReturns -or $PurchaseReturnCredit -or $OpenSupply -or $SupplierPayment -or $OrderProjects -or $TaxReceipt -or $TaxPosting -or $OrderOpening) { $env:OMNI_INDEPENDENT_RECEIPT_QUALITY_TENANT_ID = '1' }
        if ($TaxPosting) { Prepare-TaxPostingFixture }
        if ($PaidCredit) { Prepare-PaidCreditAccount }
        if ($ProjectProfit) { Prepare-ProjectProfitFixture }
        if ($ManufacturingQuality) {
            $env:OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID = '1'
            Prepare-ManufacturingFixture -IndependentQuality
        }
        if ($OpenSupply) { Prepare-OpenSupplyControls }
        if ($StocktakePending) { Prepare-StocktakeFixture }
        if ($StocktakeResolution -and !$StocktakeResolutionReplayOnly) { Prepare-StocktakeResolutionFixture }
        if ($ManufacturingCostBaseline) { Prepare-ManufacturingCostBaseline }
        if ($ManufacturingOperationCost) { Prepare-ManufacturingOperationSample }
        if ($ManufacturingCostCompletion) { $env:OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID = '1' }
        $env:OTLP_EXPORT_ENABLED = 'true'
        $env:TRACING_SAMPLING_PROBABILITY = '1.0'
        if ($observers.Count -gt 0) { Start-Services $observers }
        if (!$ReleaseRehearsal) { Start-Services $platform }
        if ($ReleaseRehearsal) {
            Start-Apps -Replace -WithoutScheduler:$RestorePilotBackup
        } elseif ($ClosingSnapshot -or $ClosingRecovery -or $ManufacturingCloseReview -or $ManufacturingCloseExecute) {
            Start-Services @($services | Where-Object { $_ -notin @('omni-finance', 'omni-frontend') })
            Start-Services @('omni-finance', 'omni-frontend') -Replace
        } elseif ($InventoryOpening) {
            Start-Services @('omni-auth', 'omni-base', 'omni-master') -Replace
            Start-Services @('omni-inventory') -Replace
            Start-Services @('omni-finance', 'omni-gateway', 'omni-frontend') -Replace
        } elseif ($SubledgerOpening) {
            Start-Services @('omni-auth') -Replace
            Start-Services @('omni-base', 'omni-master', 'omni-srm', 'omni-workflow', 'omni-inventory')
            Start-Services @('omni-finance') -Replace
            Start-Services @('omni-gateway', 'omni-frontend')
        } elseif ($OrderOpening) {
            Start-Services @('omni-auth') -Replace
            Start-Services @('omni-base', 'omni-master', 'omni-srm')
            Start-Services @('omni-inventory', 'omni-finance') -Replace
            Start-Services @('omni-procurement', 'omni-sales', 'omni-frontend') -Replace
            Start-Services @('omni-gateway')
        } elseif ($AssetOpening) {
            Start-Services @('omni-auth') -Replace
            Start-Services @('omni-base', 'omni-master')
            Start-Services @('omni-asset') -Replace
            Start-Services @('omni-finance') -Replace
            Start-Services @('omni-gateway', 'omni-frontend')
        } elseif ($OpeningCutover) {
            Start-Services @('omni-auth') -Replace
            Start-Services @('omni-base', 'omni-master', 'omni-srm', 'omni-asset', 'omni-inventory')
            Start-Services @('omni-procurement', 'omni-sales') -Replace
            Start-Services @('omni-finance') -Replace
            Start-Services @('omni-gateway', 'omni-frontend')
        } elseif ($ManufacturingCostCompletion) {
            Start-Services @('omni-auth', 'omni-base', 'omni-master')
            Start-Services @('omni-finance', 'omni-inventory')
            Start-Services @('omni-gateway', 'omni-manufacturing', 'omni-frontend')
        } elseif ($OpenSupply) {
            Start-Services @($services | Where-Object { $_ -ne 'omni-manufacturing' })
            Start-Services @('omni-manufacturing')
        } elseif ($PayrollPayment) {
            Start-Services @('omni-auth', 'omni-base', 'omni-master', 'omni-workflow')
            Start-Services @('omni-finance')
            Start-Services @('omni-gateway', 'omni-hr', 'omni-frontend')
        } elseif ($ReceiptOrdering) {
            Start-Services @($services | Where-Object { $_ -ne 'omni-procurement' })
            $previousJobSetting = [Environment]::GetEnvironmentVariable('XXL_JOB_ENABLED', 'Process')
            try {
                $env:XXL_JOB_ENABLED = 'false'
                Start-Services @('omni-procurement') -Replace
            } finally {
                Restore-Variable 'XXL_JOB_ENABLED' $previousJobSetting
            }
        } elseif ($TradeLedger) {
            $providersFirst = @('omni-auth', 'omni-base', 'omni-master', 'omni-workflow', 'omni-procurement')
            Start-Services $providersFirst
            Start-Services @($services | Where-Object { $_ -notin $providersFirst })
        } elseif ($SupplierPayment -or $ProjectPayment -or $ProjectLabor -or $BankStatement -or $TaxReconciliation) {
            Start-Services @('omni-master')
            Start-Services @($services | Where-Object { $_ -ne 'omni-master' })
        } else {
            Start-Services $services
        }
        Save-Record "business-window-$stamp.tsv" ($pilot + @(Read-Apps (Read-Model) -RequireCurrent -Services $services -Candidate $Candidate))
        if ($ReceiptOrdering) {
            Invoke-PilotApi $Model -Setup
            Invoke-PilotApi $Model -ReceiptReleaseOnly
            Invoke-ReceiptOrdering
            Invoke-PilotApi $Model
            return
        }
        if ($OrderProjectsReleaseMessage) { Resume-OrderProjectReceiptRelease $OrderProjectsReleaseMessage }
        if ($ProjectPaymentReplayOnly) {
            Invoke-ProjectPaymentReplay
            return
        }
        if ($StocktakeResolutionReplayOnly) {
            Invoke-StocktakeResolutionReplay
            return
        }
        if ($IssueRounding) {
            Invoke-IssueRoundingApi $Model
        } else {
            if (!$SupplierPaymentResume -and !$ManufacturingCostBaseline -and !$ManufacturingOperationCost -and !$ManufacturingCloseReview -and !$ManufacturingCloseExecute -and !$ClosingRecovery -and !$ClosingSnapshot -and !$ProjectLabor -and !$PayrollInput -and !$TaxReceipt -and !$TaxReconciliation -and !$SimulatedTax -and !$SimulatedBank -and !$SimulatedPayroll -and !$PurchaseReturnCredit -and !$TradeLedger -and !$historicalClose -and !$AssetOpening) {
                Invoke-PilotApi $Model -Setup
            }
            Invoke-PilotApi $Model -WindowStart $windowStart
        }
    } finally {
        docker compose @compose stop @services @observers @platform rocketmq-broker rocketmq-namesrv redis | Out-Null
        Require-Docker '停止隔离业务验收应用'
        foreach ($item in $volumes.GetEnumerator()) {
            Restore-Variable $item.Value.Key $restore[$item.Value.Key]
        }
        $model = Read-Model
        foreach ($item in $volumes.GetEnumerator()) {
            if ($model.volumes[$item.Value.Name].name -ne $originalVolumes[$item.Key]) {
                throw '恢复原业务运行前卷解析与验收前不同'
            }
        }
        Start-Services @('mysql')
        docker compose @compose up --no-start --no-deps --no-build redis rocketmq-broker | Out-Null
        Require-Docker '恢复原 Redis 和 RocketMQ 挂载'
        $restored = @(Inspect-Volumes $originalVolumes -AllowStopped)
        if ((Read-ClosedFingerprint (Get-ServiceContainer 'mysql')) -ne $fingerprint) {
            throw '切回后原库关账指纹不一致'
        }
        Save-Record "restored-$stamp.tsv" (@("closed=$fingerprint") + $restored)
        Write-Output "原业务卷和运行集合已恢复，记录 $record/restored-$stamp.tsv"
    }
}

Push-Location -LiteralPath $root
$keys = @($volumes.Values | ForEach-Object { $_.Key }) + $sampling +
    @('OMNI_INDEPENDENT_RECEIPT_QUALITY_TENANT_ID', 'OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID')
$restore = @{}
foreach ($name in $keys) { $restore[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
try {
    $endpoint = docker context inspect --format '{{.Endpoints.docker.Host}}'
    Require-Docker '核对本机 Docker'
    if ($endpoint -notmatch '^(npipe|unix)://') { throw '要求本机 Docker 引擎' }
    $model = Read-Model
    if ($businessStep) {
        $candidate = if ($ReleaseCandidate) { Read-ReleaseCandidate $model }
        if ($candidate) { Save-Record "release-candidate-$stamp.tsv" $candidate.Proof }
        Test-BusinessPilot $model $candidate
        return
    }
    $original = @(Inspect-Volumes $originalVolumes)
    $before = @(Read-Apps $model)
    $sameImages = @($before | Where-Object {
        $fields = $_ -split '\|'
        $fields[0] -ne 'omni-frontend' -and $fields[2] -ne $fields[4]
    }).Count -eq 0
    $fingerprint = Read-ClosedFingerprint (Get-ServiceContainer 'mysql')
    $pending = Invoke-MigrationStatus 'original-before-window'
    if ($pending -notin @(0,17)) { throw "原卷有非预期的待迁移数 $pending" }
    Save-Record "before-window-$stamp.tsv" (@("head=$(git rev-parse HEAD)", "closed=$fingerprint") + $original + $before)
    $ready = $false
    $switched = $false
    $pilotAppsCurrent = $false
    try {
        Stop-Apps
        if ($pending -ne 0) {
            Backup-Original (Get-ServiceContainer 'mysql')
            Invoke-FormalMigration 'original-migrate'
            if ((Invoke-MigrationStatus 'original-after-migrate') -ne 0) { throw '原卷仍有待迁移项' }
            if ((Read-ClosedFingerprint (Get-ServiceContainer 'mysql')) -ne $fingerprint) { throw '原卷已关账结果出现变化' }
        }
        $ready = $true
        $switched = $true
        $pilot = @(Switch-Infra $pilotVolumes)
        Prepare-PilotPeriod
        if ($Linked) { Prepare-ManufacturingFixture }
        $env:OTLP_EXPORT_ENABLED = 'true'
        $env:TRACING_SAMPLING_PROBABILITY = '1.0'
        Start-Apps -SameImages:$sameImages
        Save-Record "pilot-window-$stamp.tsv" ($pilot + @(Read-Apps (Read-Model) -RequireCurrent))
        $pilotAppsCurrent = $true
        Test-PilotWipContract
        Invoke-PilotApi $model
    } finally {
        if ($switched) {
            Stop-Apps
            foreach ($name in $sampling) { Restore-Variable $name $restore[$name] }
            $null = Switch-Infra $originalVolumes
        }
        if ($ready) {
            if ((Read-ClosedFingerprint (Get-ServiceContainer 'mysql')) -ne $fingerprint) { throw '切回后原卷关账指纹不同' }
            Start-Apps -SameImages:($sameImages -or $pilotAppsCurrent)
            $final = @(Read-Apps (Read-Model) -RequireCurrent)
        } else {
            docker compose @compose start @platform @apps | Out-Null
            Require-Docker '恢复仍在使用的服务版本'
            $final = @(Read-Apps $model)
        }
        Save-Record "restored-$stamp.tsv" (@("closed=$fingerprint") + @(Inspect-Volumes $originalVolumes) + $final)
        Write-Output "原业务三卷已恢复，记录 $record/restored-$stamp.tsv"
    }
} finally {
    foreach ($name in $keys) { Restore-Variable $name $restore[$name] }
    Pop-Location
}
