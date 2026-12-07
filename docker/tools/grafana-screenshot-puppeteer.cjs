const puppeteer = require('puppeteer-core');

const base = process.env.GRAFANA_URL || 'http://grafana:3000';
const user = process.env.GRAFANA_USER || 'admin';
const password = process.env.GRAFANA_PASSWORD || 'omni-local-admin';
const outputDir = process.env.GRAFANA_OUTPUT_DIR || '/evidence';

async function main() {
  const browser = await puppeteer.launch({
    headless: 'new',
    executablePath: process.env.PUPPETEER_EXECUTABLE_PATH,
    args: ['--no-sandbox', '--disable-dev-shm-usage', '--window-size=1800,1200'],
  });
  const page = await browser.newPage();
  await page.setViewport({ width: 1800, height: 1200 });
  await page.goto(`${base}/login`, { waitUntil: 'networkidle2' });
  const inputs = await page.$$('input');
  await inputs[0].type(user);
  await inputs[1].type(password);
  await page.evaluate(() => {
    const button = Array.from(document.querySelectorAll('button'))
      .find((item) => item.textContent.trim() === 'Log in');
    if (button) {
      button.click();
    }
  });
  await page.waitForNavigation({ waitUntil: 'networkidle2', timeout: 30000 }).catch(() => {});

  const dashboards = [
    ['omni-platform', 'wp101-s02-grafana-platform.png', 'Healthy targets'],
    ['omni-mq', 'wp101-s02-grafana-mq.png', 'Outbox by status'],
  ];
  for (const [uid, file, marker] of dashboards) {
    await page.goto(
      `${base}/d/${uid}/view?orgId=1&from=now-30m&to=now&refresh=10s&kiosk`,
      { waitUntil: 'networkidle2' },
    );
    await page.waitForFunction(
      (text) => document.body.innerText.includes(text),
      { timeout: 30000 },
      marker,
    );
    await new Promise((resolve) => setTimeout(resolve, 20000));
    const panels = await page.$$eval('[data-testid="panel"]', (items) => items.length);
    console.log(`${uid}: marker=${marker}, panels=${panels}`);
    await page.screenshot({ path: `${outputDir}/${file}`, fullPage: true });
  }
  await browser.close();
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
