#!/usr/bin/env node
/**
 * WP-1 非 UI 引用材料高清实证截图生成器（四语标题栏本地化 + 真实源码/实时容器命令输出）。
 *
 * 读取仓库内真实源码、配置文件与实时 Docker 运行输出，使用 Playwright Chromium 渲染为
 * 清雅统一阅读风格的高清 PNG 截图，输出至 /scratch/captures-v2/evidence/{locale}/。
 */
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const { chromium } = require('/workspace/omni-frontend/node_modules/@playwright/test');

const ROOT = '/workspace';
const OUT_ROOT = '/scratch/captures-v2/evidence';
const LOCALES = ['zh-CN', 'en-US', 'ja-JP', 'ko-KR'];

const readLines = (relPath, startLine, endLine) => {
  const full = relPath.startsWith('/') ? relPath : path.join(ROOT, relPath);
  const lines = fs.readFileSync(full, 'utf8').replace(/\r\n?/g, '\n').split('\n');
  const slice = lines.slice(startLine - 1, endLine);
  return slice.map((l, idx) => `${String(startLine + idx).padStart(4, ' ')} | ${l}`).join('\n');
};

const readPresetSummary = () => {
  const dir = path.join(ROOT, 'scaffold/presets');
  const files = fs.readdirSync(dir).filter((f) => f.endsWith('.yaml')).sort();
  return files.map((f) => {
    const raw = fs.readFileSync(path.join(dir, f), 'utf8').replace(/\r\n?/g, '\n');
    const lines = raw.split('\n').slice(0, 14).join('\n');
    return `# scaffold/presets/${f}\n${lines}`;
  }).join('\n\n');
};

const CARDS = [
  {
    name: 'evidence-docker-compose-ps.png',
    sourceRef: 'docker compose ps (omni-stack 25 healthy containers)',
    titles: {
      'zh-CN': '本地 Docker 全栈容器运行状态实证（25 个服务全部健康运行）',
      'en-US': 'Live Docker Stack Runtime Verification (25 Healthy Containers)',
      'ja-JP': 'ローカル Docker フルスタック稼働証跡（25 コンテナ正常稼働）',
      'ko-KR': '로컬 Docker 풀스택 런타임 증빙 (25개 컨테이너 정상 가동)',
    },
    getBody: () => fs.readFileSync('/scratch/live-docker-ps.txt', 'utf8').replace(/\r\n?/g, '\n').trim(),
  },
  {
    name: 'evidence-omni-cli-presets.png',
    sourceRef: 'scaffold/presets/{core,workflow,crm,supply-chain,full,erp-full}.yaml',
    titles: {
      'zh-CN': '六种脚手架预设配置清单实证（scaffold/presets/*.yaml）',
      'en-US': 'Six Scaffold Preset Definitions (scaffold/presets/*.yaml)',
      'ja-JP': '6 種スキャフォールドプリセット定義（scaffold/presets/*.yaml）',
      'ko-KR': '6종 스캐폴드 프리셋 정의 (scaffold/presets/*.yaml)',
    },
    getBody: () => readPresetSummary(),
  },
  {
    name: 'evidence-backend-pom-modules.png',
    sourceRef: 'omni-backend/pom.xml (29 Maven Reactor Modules)',
    titles: {
      'zh-CN': '后端 Maven 多模块聚合结构实证（omni-backend/pom.xml，共 29 个子模块）',
      'en-US': 'Backend Maven Reactor Module Map (omni-backend/pom.xml, 29 Modules)',
      'ja-JP': 'バックエンド Maven リアクター構成（omni-backend/pom.xml・全 29 モジュール）',
      'ko-KR': '백엔드 Maven 멀티모듈 구성 (omni-backend/pom.xml, 총 29개 모듈)',
    },
    getBody: () => readLines('omni-backend/pom.xml', 1, 65),
  },
  {
    name: 'evidence-common-mybatis-chain.png',
    sourceRef: 'omni-backend/omni-auth/src/main/java/com/omni/auth/config/MyBatisPlusConfig.java',
    titles: {
      'zh-CN': 'MyBatis-Plus 拦截器注册顺序实证（数据权限先于分页插件）',
      'en-US': 'MyBatis-Plus Interceptor Order Proof (DataPermission Before Pagination)',
      'ja-JP': 'MyBatis-Plus インターセプタ順序証跡（データ権限をページング前に登録）',
      'ko-KR': 'MyBatis-Plus 인터셉터 순서 증빙 (데이터 권한을 페이징 이전에 등록)',
    },
    getBody: () => readLines('omni-backend/omni-auth/src/main/java/com/omni/auth/config/MyBatisPlusConfig.java', 1, 70),
  },
  {
    name: 'evidence-common-redis-boundary.png',
    sourceRef: 'omni-backend/omni-common-redis/pom.xml & omni-common-redis-reactive/pom.xml',
    titles: {
      'zh-CN': '阻塞式与响应式 Redis 公共库物理隔离实证（Servlet vs WebFlux）',
      'en-US': 'Blocking vs Reactive Redis Library Separation (Servlet vs WebFlux)',
      'ja-JP': '同期・リアクティブ Redis 共通ライブラリの分離証跡（Servlet 対 WebFlux）',
      'ko-KR': '블로킹 vs 리액티브 Redis 공통 라이브러리 분리 증빙 (Servlet 대 WebFlux)',
    },
    getBody: () => [
      '# omni-backend/omni-common-redis/pom.xml (Servlet blocking starter)',
      readLines('omni-backend/omni-common-redis/pom.xml', 1, 35),
      '',
      '# omni-backend/omni-common-redis-reactive/pom.xml (Gateway WebFlux reactive starter)',
      readLines('omni-backend/omni-common-redis-reactive/pom.xml', 1, 35),
    ].join('\n'),
  },
  {
    name: 'evidence-common-mqlog-outbox.png',
    sourceRef: 'omni-backend/omni-common-core/.../ReliableMessageRelay.java & 0001-mq-schema.yaml',
    titles: {
      'zh-CN': '事务性 Outbox 显式租户发送接口与统一建表迁移实证',
      'en-US': 'Transactional Outbox Explicit-Tenant Interface & Liquibase Schema',
      'ja-JP': 'トランザクション Outbox 明示テナント送信契約と Liquibase スキーマ',
      'ko-KR': '트랜잭션 Outbox 명시적 테넌트 인터페이스 및 Liquibase 스키마',
    },
    getBody: () => [
      '# ReliableMessageRelay.java',
      readLines('omni-backend/omni-common-core/src/main/java/com/omni/common/core/mq/ReliableMessageRelay.java', 1, 35),
      '',
      '# database/changelog/common/0001-mq-schema.yaml',
      readLines('database/changelog/common/0001-mq-schema.yaml', 1, 42),
    ].join('\n'),
  },
  {
    name: 'evidence-common-operlog-aspect.png',
    sourceRef: 'omni-backend/omni-common-operlog/src/main/java/com/omni/common/operlog/aspect/OperLogAspect.java',
    titles: {
      'zh-CN': '统一操作日志切面与敏感字段脱敏实现实证（OperLogAspect.java）',
      'en-US': 'Unified Operation Log Aspect & Sensitive Field Masking (OperLogAspect.java)',
      'ja-JP': '統合操作ログアスペクトと機微項目マスキング実装（OperLogAspect.java）',
      'ko-KR': '통합 작업 로그 애스펙트 및 민감 필드 마스킹 구현 (OperLogAspect.java)',
    },
    getBody: () => readLines('omni-backend/omni-common-operlog/src/main/java/com/omni/common/operlog/aspect/OperLogAspect.java', 1, 68),
  },
  {
    name: 'evidence-gateway-routes-security.png',
    sourceRef: 'omni-backend/omni-gateway/src/main/java/com/omni/gateway/filter/AuthFilter.java & application.yml',
    titles: {
      'zh-CN': '网关认证白名单与内部接口拦截配置实证（AuthFilter + no://op）',
      'en-US': 'Gateway Auth Whitelist & Internal Route Blocking (AuthFilter + no://op)',
      'ja-JP': 'ゲートウェイ認証ホワイトリストと内部 API 遮断設定（AuthFilter + no://op）',
      'ko-KR': '게이트웨이 인증 화이트리스트 및 내부 경로 차단 설정 (AuthFilter + no://op)',
    },
    getBody: () => [
      '# omni-gateway AuthFilter.java',
      readLines('omni-backend/omni-gateway/src/main/java/com/omni/gateway/filter/AuthFilter.java', 25, 65),
      '',
      '# omni-gateway application.yml (internal route blocking excerpt)',
      readLines('omni-backend/omni-gateway/src/main/resources/application.yml', 1, 36),
    ].join('\n'),
  },
  {
    name: 'evidence-harness-quality-gates.png',
    sourceRef: 'compose.tools.yaml (documentation & cli verification pipeline)',
    titles: {
      'zh-CN': '容器化文档与 Harness 质量门禁流水线配置实证（compose.tools.yaml）',
      'en-US': 'Containerized Documentation & Harness Quality Gate Pipeline (compose.tools.yaml)',
      'ja-JP': 'コンテナ化ドキュメント・Harness 品質ゲート定義（compose.tools.yaml）',
      'ko-KR': '컨테이너 기반 문서 및 Harness 품질 게이트 파이프라인 (compose.tools.yaml)',
    },
    getBody: () => readLines('compose.tools.yaml', 1, 71),
  },
  {
    name: 'evidence-cargo-booking-flags-sql.png',
    sourceRef: 'scripts/sql/seed/booking.sql (bkg_config_flag & AWB/Rule baseline)',
    titles: {
      'zh-CN': '航空货运 6 项租户特征开关种子定义实证（scripts/sql/seed/booking.sql）',
      'en-US': 'Air Cargo 6 Tenant Feature Flags Seed Definition (scripts/sql/seed/booking.sql)',
      'ja-JP': '航空貨物 6 種テナント制御フラグ初期データ定義（scripts/sql/seed/booking.sql）',
      'ko-KR': '항공 화물 6종 테넌트 기능 스위치 시드 정의 (scripts/sql/seed/booking.sql)',
    },
    getBody: () => {
      const text = fs.readFileSync(path.join(ROOT, 'scripts/sql/seed/booking.sql'), 'utf8').replace(/\r\n?/g, '\n');
      const lines = text.split('\n');
      const idx = lines.findIndex((l) => l.includes('bkg_config_flag'));
      const start = Math.max(0, idx - 2);
      return lines.slice(start, start + 38).map((l, i) => `${String(start + i + 1).padStart(4, ' ')} | ${l}`).join('\n');
    },
  },
  {
    name: 'evidence-erp-outbox-topology.png',
    sourceRef: 'omni-backend/omni-db-migrator/.../MigrationTargetCatalog.java (19 DBs / 14 Outbox)',
    titles: {
      'zh-CN': '全栈 19 库统一迁移目录与 Outbox 业务库边界实证（MigrationTargetCatalog.java）',
      'en-US': 'Unified 19-Database Migration Catalog & Outbox Topology (MigrationTargetCatalog.java)',
      'ja-JP': '全 19 DB 統合マイグレーション目録と Outbox 境界（MigrationTargetCatalog.java）',
      'ko-KR': '통합 19개 DB 마이그레이션 카탈로그 및 Outbox 경계 (MigrationTargetCatalog.java)',
    },
    getBody: () => readLines('omni-backend/omni-db-migrator/src/main/java/com/omni/dbmigrator/migration/MigrationTargetCatalog.java', 1, 65),
  },
  {
    name: 'evidence-observability-slo-alerts.png',
    sourceRef: 'observability/prometheus/alerts.yml & observability/alloy/config.alloy',
    titles: {
      'zh-CN': '可观测性告警规则与 Alloy 日志采集配置实证（observability/）',
      'en-US': 'Observability Prometheus Alert Rules & Alloy Pipeline (observability/)',
      'ja-JP': '可観測性アラート規則と Alloy ログ収集設定（observability/）',
      'ko-KR': '관측 가능성 알림 규칙 및 Alloy 로그 수집 설정 (observability/)',
    },
    getBody: () => [
      '# observability/prometheus/alerts.yml',
      readLines('observability/prometheus/alerts.yml', 1, 38),
      '',
      '# observability/alloy/config.alloy',
      readLines('observability/alloy/config.alloy', 1, 28),
    ].join('\n'),
  },
];

const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

function renderHtml(title, sourceRef, body) {
  return `<!doctype html>
<html>
<head>
<meta charset="utf-8" />
<style>
  * { box-sizing: border-box; }
  body {
    margin: 0;
    padding: 28px;
    background: #f6f8fa;
    font-family: "Noto Sans SC", "Noto Sans JP", "Noto Sans KR", -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    color: #1f2328;
  }
  .card {
    width: 1384px;
    background: #ffffff;
    border: 1px solid #d0d7de;
    border-radius: 10px;
    overflow: hidden;
    box-shadow: 0 2px 8px rgba(15, 23, 42, 0.05);
  }
  .header {
    padding: 16px 24px;
    background: #f8fafc;
    border-bottom: 1px solid #e2e8f0;
    display: flex;
    justify-content: space-between;
    align-items: baseline;
    gap: 16px;
  }
  .title {
    font-size: 16px;
    font-weight: 500;
    color: #1f2328;
  }
  .source {
    font-size: 12px;
    color: #57606a;
    font-family: "JetBrains Mono", "Fira Code", Consolas, monospace;
  }
  pre {
    margin: 0;
    padding: 18px 24px;
    font-family: "JetBrains Mono", "Fira Code", Consolas, "DejaVu Sans Mono", monospace;
    font-size: 12.5px;
    line-height: 1.52;
    color: #24292f;
    background: #ffffff;
    white-space: pre-wrap;
    word-break: break-word;
  }
</style>
</head>
<body>
  <div class="card">
    <div class="header">
      <div class="title">${esc(title)}</div>
      <div class="source">${esc(sourceRef)}</div>
    </div>
    <pre>${esc(body)}</pre>
  </div>
</body>
</html>`;
}

async function main() {
  const browser = await chromium.launch();
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1 });
  const page = await context.newPage();
  const records = [];

  try {
    for (const locale of LOCALES) {
      const dir = path.join(OUT_ROOT, locale);
      fs.mkdirSync(dir, { recursive: true });
      for (const card of CARDS) {
        const body = card.getBody();
        await page.setContent(renderHtml(card.titles[locale], card.sourceRef, body), { waitUntil: 'load' });
        const outPath = path.join(dir, card.name);
        await page.locator('.card').screenshot({ path: outPath });
        const buf = fs.readFileSync(outPath);
        records.push({
          locale,
          name: card.name,
          sourceRef: card.sourceRef,
          sha256: crypto.createHash('sha256').update(buf).digest('hex'),
          width: buf.readUInt32BE(16),
          height: buf.readUInt32BE(20),
          bytes: buf.length,
        });
      }
    }
  } finally {
    await browser.close();
  }

  fs.writeFileSync(path.join(OUT_ROOT, 'receipt.json'), JSON.stringify({ generated_at: new Date().toISOString(), count: records.length, records }, null, 2) + '\n');
  console.log(`EVIDENCE_CARDS_OK total=${records.length}`);
}

main().catch((err) => { console.error(err); process.exit(1); });
