#requires -Version 7.4
[CmdletBinding()]
param(
    [ValidateSet('Fresh', 'Upgrade', 'Pilot')]
    [string[]]$Phase = @('Fresh', 'Upgrade'),
    [switch]$Resume,
    [ValidatePattern('^WP-B(?:0[1-9]|1[0-2])/S0[1-4]$')]
    [string]$BusinessStep,
    [ValidatePattern('^[a-z0-9][a-z0-9-]{0,31}$')]
    [string]$WindowKey
)

$ErrorActionPreference = 'Stop'
if ($WindowKey -and !$BusinessStep) { throw '独立迁移窗口须指定业务 Step' }
$compose = @('-p', 'omni-stack', '--profile', 'full')
$tools = @('-p', 'omni-stack-tools', '-f', 'compose.tools.yaml')
$services = @('auth', 'base', 'workflow', 'crm', 'srm', 'procurement', 'asset',
    'master', 'inventory', 'finance', 'sales', 'manufacturing', 'project', 'hr')
$schemas = @($services | ForEach-Object { "omni_$_" }) + @('nacos_config', 'xxl_job')
$evidenceVolume = if ($BusinessStep) { 'omni-stack_erp-business-evidence' } else { 'omni-stack_erp-repair-evidence' }
$evidenceDirectory = if ($BusinessStep) { "/evidence/v1.0/$BusinessStep/migration" } else { '/evidence/v1.0/WP-R09/window' }
$volumeNamespace = if ($BusinessStep) { 'erp-business-' + $BusinessStep.ToLowerInvariant().Replace('/', '-') } else { 'erp-repair' }
if ($WindowKey) {
    $evidenceDirectory = "$evidenceDirectory/$WindowKey"
    $volumeNamespace = "$volumeNamespace-$WindowKey"
}
$volumeVariable = 'OMNI_MYSQL_VOLUME_NAME'
$baselineJar = '/evidence/v1.0/WP-R09/baseline/app.jar'
$baselineSha = '811838c88e2c580639c97659ebc61ba538549b161f4d86e5c0717180bd76aae7'
$mysqlCommand = 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --protocol=socket --batch --raw --skip-column-names --default-character-set=utf8mb4'
$runStamp = Get-Date -Format 'yyyyMMdd-HHmmss'

function Require-DockerSuccess([string]$Operation) {
    if ($LASTEXITCODE -ne 0) { throw "$Operation 失败，退出码 $LASTEXITCODE" }
}

function Restore-ProcessVariable([string]$Name, $PreviousValue) {
    $path = "Env:\$Name"
    if ($null -eq $PreviousValue) {
        if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path }
    } else {
        Set-Item -LiteralPath $path -Value $PreviousValue
    }
}

function Read-Sql([string]$Container, [string]$Sql) {
    $result = @($Sql | docker exec -i $Container sh -c $mysqlCommand)
    Require-DockerSuccess '隔离 SQL'
    $result
}

function Save-Evidence([string]$Name, [object[]]$Lines) {
    $writeEvidence = 'umask 077; mkdir -p "$1" && cat > "$1/$2"'
    ($Lines -join [char]10) | docker compose @tools run --rm -T -v "$($evidenceVolume):/evidence" frontend sh -c $writeEvidence sh $evidenceDirectory $Name | Out-Null
    Require-DockerSuccess "保存证据 $Name"
}

function Read-Evidence([string]$Name, [switch]$Optional) {
    $read = 'if test -s "$1/$2"; then cat "$1/$2"; else exit 3; fi'
    $result = @(docker compose @tools run --rm -T -v "$($evidenceVolume):/evidence:ro" frontend sh -c $read sh $evidenceDirectory $Name)
    if ($Optional -and $LASTEXITCODE -eq 3) { return }
    Require-DockerSuccess "读取原始证据 $Name"
    $result
}

function Model {
    $json = docker compose @compose config --format json
    Require-DockerSuccess 'Compose 配置检查'
    ConvertFrom-Json -InputObject ($json -join [char]10) -AsHashtable
}

function Get-MySql([string]$Volume) {
    $ids = @(docker compose @compose ps -q mysql)
    Require-DockerSuccess '读取 MySQL 标识'
    if ($ids.Count -ne 1) { throw '标准 Compose 必须有且仅有一个 MySQL' }
    $format = '{{range .Mounts}}{{if eq .Destination "/var/lib/mysql"}}{{.Type}}|{{.Name}}{{end}}{{end}}'
    $mount = docker inspect --format $format $ids[0]
    Require-DockerSuccess '读取 MySQL 数据卷'
    if ($mount -ne "volume|$Volume") { throw "实际挂载与授权数据卷不一致: $mount" }
    $ids[0]
}

function Wait-Running([string[]]$Ids) {
    if ($Ids.Count -eq 0) { return }
    $deadline = [DateTime]::UtcNow.AddMinutes(5)
    do {
        $format = '{{.State.Status}}|{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}'
        $states = @(docker inspect --format $format @Ids)
        Require-DockerSuccess '检查容器健康'
        $unready = @($states | Where-Object { $_ -notin @('running|healthy', 'running|none') })
        if ($unready.Count -eq 0) { return }
        Start-Sleep -Seconds 3
    } while ([DateTime]::UtcNow -lt $deadline)
    throw "容器未就绪: $($unready -join ', ')"
}

function Start-MySql([string]$Volume) {
    if ((Model).volumes['omni-mysql-data'].name -ne $Volume) { throw 'Compose 解析的数据卷与目标不同' }
    docker compose @compose up -d --no-deps --force-recreate --no-build mysql | Out-Null
    Require-DockerSuccess '原位替换 MySQL'
    $id = Get-MySql $Volume
    Wait-Running @($id)
    $id
}

function Fingerprint([string]$Container) {
    Read-Sql $Container @'
SELECT COUNT(*), COALESCE(BIT_XOR(CRC32(CONCAT_WS('|', id, tenant_id, ledger_id, period_code, status,
       COALESCE(closing_voucher_id,''), COALESCE(watermark,''), COALESCE(check_result,'')))),0)
FROM omni_finance.fin_closing_batch WHERE status='CLOSED';
'@
}

function Print-Migration([string]$Name, [object[]]$OutputLines, [int]$Code) {
    Save-Evidence "$Name-$runStamp.log" (@("exit=$Code") + $OutputLines)
    $OutputLines | Where-Object { $_ -match 'Container |pending=|Ran:|Run:|已核实业务账号|种子数据校验完成|校验失败|断言失败|执行成功: command=|Exception:' } |
        Select-Object -Last 29 | Write-Output
}

function Run-Current([string]$Name, [string]$Command) {
    if ($Command -eq 'migrate') {
        docker compose @compose up -d --no-deps --no-build --force-recreate omni-db-migrator | Out-Null
        Require-DockerSuccess '原位启动正式迁移器'
        $id = docker compose @compose ps -a -q omni-db-migrator
        Require-DockerSuccess '读取正式迁移器容器'
        $code = [int](docker wait $id)
        Require-DockerSuccess '读取正式迁移器退出状态'
        $image = docker inspect --format '{{.Image}}' $id
        Require-DockerSuccess '读取正式迁移器镜像'
        $lines = @("Container $id image=$image command=$Command exit=$code")
        $lines += @(docker logs $id 2>&1)
        Require-DockerSuccess '读取正式迁移日志'
    } else {
        $lines = @(docker compose @compose run --rm --no-deps -T -e "DB_MIGRATOR_COMMAND=$Command" omni-db-migrator 2>&1)
        $code = $LASTEXITCODE
    }
    Print-Migration $Name $lines $code
    if ($code -ne 0) { throw "$Name 退出 $code。原始输出保存在 Docker 证据卷。" }
}

function Run-Baseline($MigrationEnvironment) {
    $oldEnvironment = @{}
    $forward = foreach ($key in $MigrationEnvironment.Keys) {
        $oldEnvironment[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
        [Environment]::SetEnvironmentVariable($key, [string]$MigrationEnvironment[$key], 'Process')
        '-e'
        $key
    }
    try {
        $runBaseline = 'set -e; echo "$1  $2" | sha256sum -c -; exec java -jar "$2"'
        $lines = @(docker compose @tools -f docker/tools/compose.erp-repair.yaml run --rm -T --entrypoint sh @forward backend -c $runBaseline sh $baselineSha $baselineJar 2>&1)
        $code = $LASTEXITCODE
        Print-Migration 'upgrade-baseline' $lines $code
        if ($code -ne 0) {
            $failures = @($lines | Where-Object { $_ -match '种子断言失败: id=' })
            $master = @($failures | Where-Object { $_ -match
                'id=master-sku-catalog, expectedRows=4, actualRows=3,.*actualSha256=0f81d7741632c61f6d5ee001ceab85d1ed31c6a9d9185b647b20eca7b312a42e' })
            $finance = @($failures | Where-Object { $_ -match
                'id=finance-pilot-ledger, expectedRows=26, actualRows=26,.*actualSha256=3de468340205bb37c1f89d9e47d751ff4cb4cad43b8269dba30232526e142a02' })
            if ($failures.Count -ne 2 -or $master.Count -ne 1 -or $finance.Count -ne 1) {
                throw "原版迁移器出现其他失败，退出 $code"
            }
            Write-Output '原版已复现 SKU 与期间状态两项种子断言失败。保留历史台账供正式升级核验。'
        }
    } finally {
        foreach ($key in $oldEnvironment.Keys) {
            Restore-ProcessVariable $key $oldEnvironment[$key]
        }
    }
}

function Read-MigrationHistory([string]$Container) {
    $queries = foreach ($schema in $schemas) {
        "SELECT '$schema',ID,AUTHOR,FILENAME,COALESCE(MD5SUM,''),EXECTYPE,ORDEREXECUTED FROM $schema.DATABASECHANGELOG ORDER BY ORDEREXECUTED,ID;"
    }
    Read-Sql $Container ($queries -join [char]10)
}

function Old-Voucher([string]$Container) {
    Read-Sql $Container @'
SELECT v.id,v.source_action_id,v.period_code,v.business_date,v.currency_code,v.total_debit,v.total_credit,
       p.status,line.line_no,line.account_code,line.debit_amount,line.credit_amount
  FROM omni_finance.fin_voucher v JOIN omni_finance.fin_period p ON p.id=v.period_id
  JOIN omni_finance.fin_voucher_line line ON line.voucher_id=v.id AND line.tenant_id=v.tenant_id
 WHERE v.tenant_id=1 AND v.source_action_id='PAYROLL:ERP-FIX-R09-LEGACY'
 ORDER BY line.line_no;
'@
}

function Seed-OldVoucher([string]$Container) {
    Read-Sql $Container @'
USE omni_finance;
START TRANSACTION;
SET @ledger=(SELECT id FROM fin_ledger WHERE tenant_id=1 AND ledger_code='LEDGER-PILOT-01');
SET @period=(SELECT id FROM fin_period WHERE tenant_id=1 AND ledger_id=@ledger AND period_code='2026-10');
INSERT INTO fin_voucher (tenant_id,ledger_id,legal_entity_code,period_id,period_code,voucher_no,voucher_date,
  business_date,source_domain,source_action_id,posting_type,rule_version,currency_code,total_debit,total_credit)
VALUES (1,@ledger,'LE-PILOT-01',@period,'2026-10','ERP-FIX-R09-V','2026-10-02','2026-10-02',
  'PAYROLL','PAYROLL:ERP-FIX-R09-LEGACY','PAYROLL','POSTING-RULES-v1:v1','CNY',50.00,50.00);
SET @voucher=LAST_INSERT_ID();
INSERT INTO fin_voucher_line (tenant_id,voucher_id,line_no,account_code,account_name,debit_amount,credit_amount,source_document_id)
VALUES (1,@voucher,1,'6601','Synthetic expense',50.00,0.00,'ERP-FIX-R09-LEGACY'),
       (1,@voucher,2,'2211','Synthetic payroll payable',0.00,50.00,'ERP-FIX-R09-LEGACY');
UPDATE fin_period SET status='CLOSED' WHERE tenant_id=1 AND ledger_id=@ledger AND id=@period;
COMMIT;
'@
}

function Read-LegacyBankRows([string]$Container, [switch]$Migrated) {
    $scope = if ($Migrated) { ' AND flow.ledger_id=batch.ledger_id AND batch.payload_sha256 IS NULL' } else { '' }
    Read-Sql $Container @"
SELECT batch.batch_key, flow.id, flow.external_key, flow.amount, flow.txn_date, flow.status
FROM omni_finance.fin_bank_batch batch JOIN omni_finance.fin_bank_line flow
  ON flow.tenant_id=batch.tenant_id AND flow.batch_id=batch.id
WHERE batch.tenant_id=1 AND batch.batch_key='ERP-B07-LEGACY-UPGRADE'$scope;
"@
}

function Seed-LegacyBankRows([string]$Container) {
    $prior = @(Read-Evidence 'upgrade-bank-before.tsv' -Optional)
    if ($prior.Count -gt 0) { return $prior }
    $null = Read-Sql $Container @'
INSERT IGNORE INTO omni_finance.fin_bank_batch
    (tenant_id, ledger_id, legal_entity_code, batch_key, account_code, status, row_count, create_by)
SELECT tenant_id,id,legal_entity_code,'ERP-B07-LEGACY-UPGRADE','1002','IMPORTED',1,'erp-bank-upgrade-fixture'
FROM omni_finance.fin_ledger WHERE tenant_id=1 AND ledger_code='LEDGER-PILOT-01' AND legal_entity_code='LE-PILOT-01';
INSERT IGNORE INTO omni_finance.fin_bank_line
    (tenant_id,batch_id,line_no,external_key,direction,amount,currency_code,txn_date,account_code,legal_entity_code,status,create_by)
SELECT tenant_id,id,1,'ERP-B07-LEGACY-OUT','OUT',50.00,'CNY','2026-09-05','1002',legal_entity_code,'UNMATCHED','erp-bank-upgrade-fixture'
FROM omni_finance.fin_bank_batch WHERE tenant_id=1 AND batch_key='ERP-B07-LEGACY-UPGRADE';
'@
    $prior = @(Read-LegacyBankRows $Container)
    if ($prior.Count -ne 1 -or $prior[0] -notmatch '^ERP-B07-LEGACY-UPGRADE\t[1-9][0-9]*\tERP-B07-LEGACY-OUT\t50\.00\t2026-09-05\tUNMATCHED$') {
        throw '银行升级夹具缺少既有回单'
    }
    Save-Evidence 'upgrade-bank-before.tsv' $prior
    $prior
}

function Verify-Runtime([string]$Container, [string]$Password) {
    $tables = foreach ($service in $services) {
        "CREATE TABLE IF NOT EXISTS omni_$service.erp_fix_r09_grant_probe (id INT PRIMARY KEY, amount INT NOT NULL);"
    }
    $drop = foreach ($service in $services) { "DROP TABLE IF EXISTS omni_$service.erp_fix_r09_grant_probe;" }
    $oldPassword = [Environment]::GetEnvironmentVariable('MYSQL_PWD', 'Process')
    try {
        $null = Read-Sql $Container ($tables -join [char]10)
        [Environment]::SetEnvironmentVariable('MYSQL_PWD', $Password, 'Process')
        $script = @'
set -eu
for service in "$@"; do
  schema="omni_$service"
  account=$(printf '%s_app' "$schema")
  other=omni_auth
  if [ "$schema" = "$other" ]; then other=omni_base; fi
  run_mysql() { mysql --protocol=tcp -h mysql -u "$account" -D "$schema" --batch --raw --skip-column-names -e "$1"; }
  identity=$(run_mysql "SELECT CONCAT(CURRENT_USER(),'|',DATABASE());")
  [ "$identity" = "$account@%|$schema" ]
  value=$(run_mysql "START TRANSACTION; INSERT INTO erp_fix_r09_grant_probe VALUES(1909,40); UPDATE erp_fix_r09_grant_probe SET amount=41 WHERE id=1909; SELECT amount FROM erp_fix_r09_grant_probe WHERE id=1909; DELETE FROM erp_fix_r09_grant_probe WHERE id=1909; ROLLBACK;")
  [ "$value" = "41" ]
  require_denied() {
    if reply=$(run_mysql "$1" 2>&1); then return 1; fi
    case "$reply" in
      *"ERROR 1142"*|*"ERROR 1044"*) return 0 ;;
      *) printf '%s: unexpected database response\n' "$account" >&2; return 1 ;;
    esac
  }
  require_denied "SELECT id FROM $other.erp_fix_r09_grant_probe;"
  require_denied "UPDATE $other.erp_fix_r09_grant_probe SET amount=0 WHERE id=-1;"
  require_denied "CREATE TEMPORARY TABLE erp_fix_r09_ddl_probe(id INT);"
  printf "%s DML=PASS cross_read=DENIED cross_write=DENIED ddl=DENIED\n" "$identity"
done
'@
        $script | docker exec -i -e MYSQL_PWD $Container sh -c 'tr -d "\r" | sh -s -- "$@"' sh @services
        Require-DockerSuccess '14 个运行账号验证'
    } finally {
        Restore-ProcessVariable 'MYSQL_PWD' $oldPassword
        $null = Read-Sql $Container ($drop -join [char]10)
    }
}

$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
Push-Location -LiteralPath $root
$originalOverride = [Environment]::GetEnvironmentVariable($volumeVariable, 'Process')
try {
    $endpoint = docker context inspect --format '{{.Endpoints.docker.Host}}'
    Require-DockerSuccess 'Docker context'
    if ($endpoint -notmatch '^(npipe|unix)://') { throw '要求本机 Docker 引擎' }
    $config = Model
    $originalVolume = $config.volumes['omni-mysql-data'].name
    if (!$originalVolume -or $originalVolume -match 'erp-(?:repair|business)') { throw '从原业务卷健康状态进入验证窗口' }
    $oldMySql = Get-MySql $originalVolume
    Wait-Running @($oldMySql)
    $before = (Fingerprint $oldMySql) -join [char]10
    $projectContainers = @(docker ps --filter label=com.docker.compose.project=omni-stack --format '{{.Label "com.docker.compose.service"}}|{{.ID}}')
    Require-DockerSuccess '读取标准项目运行集合'
    $platform = @($projectContainers | Where-Object { $_ -match '^(nacos|xxl-job-admin)\|' } | ForEach-Object { ($_ -split '\|', 2)[1] })
    $backend = @($projectContainers | Where-Object { $_ -match '^omni-(?!frontend\||db-migrator\|)' } | ForEach-Object { ($_ -split '\|', 2)[1] })
    $frontend = @($projectContainers | Where-Object { $_ -match '^omni-frontend\|' } | ForEach-Object { ($_ -split '\|', 2)[1] })
    if (@($projectContainers | Where-Object { $_ -match '^omni-db-migrator\|' }).Count -gt 0) {
        throw '标准迁移器仍在执行'
    }
    $originalMigrators = @(docker compose @compose ps -a -q omni-db-migrator)
    Require-DockerSuccess '记录当前迁移器容器'
    $migrationEnvironment = $config.services['omni-db-migrator'].environment
    Save-Evidence 'restore-baseline.json' @((@{ volume = $originalVolume; mysql = $oldMySql;
        closedFingerprint = $before; platform = $platform; backend = $backend; frontend = $frontend } | ConvertTo-Json))
    try {
        $stop = $frontend + $backend + $platform
        if ($stop.Count -gt 0) {
            docker stop @stop | Out-Null
            Require-DockerSuccess '停止已登记应用与平台连接'
        }
        $managedNames = ($schemas | ForEach-Object { "'$_'" }) -join ','
        foreach ($name in $Phase) {
            $phaseKey = $name.ToLowerInvariant()
            $targetVolume = "omni-stack_${volumeNamespace}-$phaseKey-omni-mysql-data"
            [Environment]::SetEnvironmentVariable($volumeVariable, $targetVolume, 'Process')
            $mysql = Start-MySql $targetVolume
            $initialTables = Read-Sql $mysql "SELECT COUNT(*) FROM information_schema.tables WHERE TABLE_SCHEMA IN ($managedNames);"
            Write-Output "$name mysql=$mysql volume=$targetVolume initial_tables=$initialTables"
            if ($initialTables -ne '0' -and !$Resume) { throw "$name 卷已有数据，核对证据后用 Resume 接续" }
            $oldBank = @()
            if ($name -eq 'Upgrade') {
                $prior = @()
                $voucher = @()
                if ($initialTables -ne '0') {
                    $prior = @(Read-Evidence 'upgrade-history-before.tsv' -Optional)
                    $voucher = @(Read-Evidence 'upgrade-voucher-before.tsv' -Optional)
                }
                if ($prior.Count -eq 0 -or $voucher.Count -eq 0) {
                    $repairHistory = '^(omni_auth\tauth-0025-|omni_procurement\tprocurement-0007-|omni_inventory\tinventory-00(09|10)-|omni_finance\tfinance-001[4-7]-|omni_sales\tsales-0003-|omni_manufacturing\tmanufacturing-000[67]-|omni_hr\thr-0002-)'
                    if ($initialTables -ne '0' -and @(Read-MigrationHistory $mysql | Where-Object { $_ -match $repairHistory }).Count -gt 0) {
                        throw '已应用修复迁移，必须先恢复原版证据'
                    }
                    Run-Baseline $migrationEnvironment
                    if (@(Old-Voucher $mysql).Count -eq 0) { $null = Seed-OldVoucher $mysql }
                    $prior = @(Read-MigrationHistory $mysql)
                    $voucher = @(Old-Voucher $mysql)
                    Save-Evidence 'upgrade-history-before.tsv' $prior
                    Save-Evidence 'upgrade-voucher-before.tsv' $voucher
                }
                if ($voucher.Count -ne 2) { throw '历史夹具未形成两条原分录' }
                if ($BusinessStep -eq 'WP-B07/S02') { $oldBank = @(Seed-LegacyBankRows $mysql) }
                Run-Current 'upgrade-before-status' 'status'
            }
            Run-Current "$phaseKey-migrate" 'migrate'
            Run-Current "$phaseKey-after-status" 'status'
            if ($name -eq 'Pilot') {
                Save-Evidence "$phaseKey-history.tsv" @(Read-MigrationHistory $mysql)
                continue
            }
            Run-Current "$phaseKey-verify-seed" 'verify-seed'
            $firstHistory = @(Read-MigrationHistory $mysql)
            if ($name -eq 'Upgrade') {
                $retained = [Collections.Generic.HashSet[string]]::new([string[]]$firstHistory)
                if (@($prior | Where-Object { !$retained.Contains($_) }).Count -ne 0) { throw '旧 migration 台账发生变化' }
                if (((Old-Voucher $mysql) -join [char]10) -ne ($voucher -join [char]10)) { throw '历史凭证或期间已改变' }
                if ($oldBank.Count -gt 0) {
                    $afterBank = @(Read-LegacyBankRows $mysql -Migrated)
                    if (($afterBank -join [char]10) -cne ($oldBank -join [char]10)) { throw '历史银行回单未保留原记录与账簿' }
                    Save-Evidence 'upgrade-bank-after.tsv' $afterBank
                }
                Write-Output "Upgrade prior_rows=$($prior.Count) new_rows=$($firstHistory.Count - $prior.Count) voucher_unchanged=true"
            }
            $grants = @(Verify-Runtime $mysql $migrationEnvironment.DB_MIGRATOR_APP_PASSWORD)
            $grants | Write-Output
            Save-Evidence "$phaseKey-runtime.txt" $grants
            Run-Current "$phaseKey-repeat" 'migrate'
            if (((Read-MigrationHistory $mysql) -join [char]10) -ne ($firstHistory -join [char]10)) { throw '重复迁移改变了台账' }
            Save-Evidence "$phaseKey-history.tsv" $firstHistory
        }
    } finally {
        $cleanupError = $null
        if ($BusinessStep) {
            $isolatedMigrators = @(docker compose @compose ps -a -q omni-db-migrator |
                Where-Object { $_ -notin $originalMigrators })
            Require-DockerSuccess '核对隔离迁移容器'
            foreach ($isolatedMigrator in $isolatedMigrators) {
                $state = docker inspect --format '{{.State.Running}}' $isolatedMigrator
                Require-DockerSuccess '读取隔离迁移容器状态'
                if ($state -eq 'true') {
                    docker stop $isolatedMigrator | Out-Null
                    Require-DockerSuccess '停止隔离迁移器'
                }
                docker rm $isolatedMigrator | Out-Null
                if ($LASTEXITCODE -ne 0) {
                    $cleanupError = "清理隔离验收迁移器失败：$isolatedMigrator"
                }
            }
        }
        Restore-ProcessVariable $volumeVariable $originalOverride
        $restored = Start-MySql $originalVolume
        if (((Fingerprint $restored) -join [char]10) -ne $before) { throw '原业务卷的已关账指纹变化，需核对' }
        foreach ($group in @(@{ name = 'platform'; ids = $platform }, @{ name = 'backend'; ids = $backend },
            @{ name = 'frontend'; ids = $frontend })) {
            if ($group.ids.Count -eq 0) { continue }
            $startIds = $group.ids
            docker start @startIds | Out-Null
            Require-DockerSuccess "恢复 $($group.name)"
            Wait-Running $startIds
            Write-Output "Restored $($group.name) ($($startIds.Count))"
        }
        Save-Evidence 'restore-result.txt' @("mysql=$restored", "volume=$originalVolume", "closed_fingerprint=$before")
        Write-Output "Original business volume restored mysql=$restored closed_fingerprint=$before"
        if ($cleanupError) { throw $cleanupError }
    }
} finally {
    Restore-ProcessVariable $volumeVariable $originalOverride
    Pop-Location
}
