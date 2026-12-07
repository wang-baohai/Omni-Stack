const { chromium } = require('playwright');

const base = process.env.GRAFANA_URL || 'http://grafana:3000';
const user = process.env.GRAFANA_USER || 'admin';
const password = process.env.GRAFANA_PASSWORD || 'omni-local-admin';
const outputDir = process.env.GRAFANA_OUTPUT_DIR || '/evidence';

async function main() {
  const browser = await chromium.launch({ args: ['--no-sandbox'] });
  const page = await browser.newPage({ viewport: { width: 1800, height: 1200 } });
  await page.goto(`${base}/login`, { waitUntil: 'networkidle' });
  await page.getByLabel('Email or username').fill(user);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await page.waitForLoadState('networkidle');

  const dashboards = [
    ['omni-platform', 'wp101-s02-grafana-platform.png'],
    ['omni-mq', 'wp101-s02-grafana-mq.png'],
  ];
  for (const [uid, file] of dashboards) {
    await page.goto(
      `${base}/d/${uid}/view?orgId=1&from=now-30m&to=now&refresh=10s&kiosk`,
      { waitUntil: 'networkidle' },
    );
    await page.waitForTimeout(12000);
    const panels = await page.locator('[data-testid="panel"]').count();
    const titles = await page.locator('[data-testid="panel"] [data-testid="panel-header"]').allInnerTexts();
    console.log(`${uid}: panels=${panels}, titles=${JSON.stringify(titles)}`);
    await page.screenshot({ path: `${outputDir}/${file}`, fullPage: true });
  }
  await browser.close();
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
