// E2E: navigation chrome and the shared page shell.
//
// Covers the mobile tab bar, the More page, and Home's shortcuts (the old Log hub). Each page must
// have one heading and keep interactive controls clear of the fixed tab bar.
//
// Written against roles, aria labels and hrefs rather than classes or pixel
// positions, so restyling a page does not break it. It asserts that chrome
// *works*, not that it looks a particular way.
//
// Usage: npm run test:navigation

import { Browser, Page, expect } from '@playwright/test';
import { launchBrowser } from './browser.js';
import { authenticateForDev } from './auth.js';

const BASE_URL = process.env.BASE_URL || 'http://localhost:8080';

// One route per shell kind: generated form, generated list, custom screen,
// dashboard, stats, and the primary surfaces.
const ROUTES = [
  '/app',
  '/app/timeline',
  '/app/more',
  '/app/timers',
  '/app/task/today',
  '/app/crud/form/habit-log/new',
  '/app/crud/habit',
  '/app/boulder/session',
  '/app/boulder/problems',
  '/app/exercise/session',
  '/app/dashboards/entities',
  '/app/stats/medication-history',
];

async function testTabBar(page: Page) {
  console.log('\n2. Mobile tab bar');
  await page.goto(`${BASE_URL}/app/timers`, { waitUntil: 'networkidle' });

  const bar = page.locator('nav[aria-label="Primary"]');
  await expect(bar).toBeVisible();

  const controls = bar.locator('a, button');
  await expect(controls).toHaveCount(5);
  const hrefs = await controls.evaluateAll((els) =>
    els.map((el) => el.getAttribute('href'))
  );
  expect(hrefs).toEqual(['/app', '/app/timers', '/app/task/today', '/app/timeline', '/app/more']);
  console.log('  [✓] five primary surfaces in expected order');

  // The surface you are on is marked — semantic, not a colour assertion.
  const current = bar.locator('[aria-current="page"]');
  await expect(current).toHaveCount(1);
  await expect(current).toHaveAttribute('href', '/app/timers');
  console.log('  [✓] active surface marked with aria-current');

  // Home must match exactly, not by prefix, or it would light up everywhere.
  await page.goto(`${BASE_URL}/app/task/today`, { waitUntil: 'networkidle' });
  const nowCurrent = page.locator('nav[aria-label="Primary"] [aria-current="page"]');
  await expect(nowCurrent).toHaveAttribute('href', '/app/task/today');
  console.log('  [✓] home does not match by prefix');
}

async function testMorePage(page: Page) {
  console.log('\n3. More page and browser Back');
  await page.goto(`${BASE_URL}/app`, { waitUntil: 'networkidle' });

  if (await page.locator('#menu-btn').count()) {
    throw new Error('The removed mobile top bar is back');
  }
  console.log('  [✓] no legacy top bar');

  const primary = page.getByRole('navigation', { name: 'Primary' });
  const more = primary.getByRole('link', { name: 'more' });
  await more.click();
  await expect(page).toHaveURL(`${BASE_URL}/app/more`);
  await expect(more).toHaveAttribute('aria-current', 'page');
  const menu = page.getByRole('main').getByRole('navigation', { name: 'Menu' });
  await expect(menu).toBeVisible();
  console.log('  [✓] "more" opens the dedicated menu page');

  await page.goBack();
  await expect(page).toHaveURL(`${BASE_URL}/app`);
  await expect(primary.getByRole('link', { name: 'home' })).toHaveAttribute('aria-current', 'page');
  await expect(page.locator('#sidebar')).toBeHidden();
  await expect(menu).toHaveCount(0);
  console.log('  [✓] Back returns to Home');
}

async function testLogHub(page: Page) {
  console.log('\n4. Home shortcuts replace the /app/log hub');
  await page.goto(`${BASE_URL}/app/log`, { waitUntil: 'networkidle' });
  await expect(page).toHaveURL(`${BASE_URL}/app`);
  const links = page.locator('#side-bar-page-content a[href*="/app/crud/form/"]');
  const n = await links.count();
  if (n < 8) throw new Error(`Home should list the logging destinations, found ${n}`);
  console.log(`  [✓] /app/log lands on Home with ${n} log-form shortcuts`);
}

async function testShellInvariants(browser: Browser) {
  console.log('\n5. Shell invariants across every kind of page');

  const mobile = await browser.newPage({
    viewport: { width: 375, height: 812 }, isMobile: true, hasTouch: true,
  });
  await authenticateForDev(mobile, `e2e-nav-${Date.now()}@localhost`);

  for (const route of ROUTES) {
    await mobile.goto(`${BASE_URL}${route}`, { waitUntil: 'networkidle' });
    await mobile.waitForTimeout(600);

    // a) exactly one page heading
    const h1s = await mobile.locator('#side-bar-page-content h1').count();
    if (h1s !== 1) {
      throw new Error(`${route}: expected 1 h1 in the content area, found ${h1s}`);
    }

    // b) nothing interactive hidden behind the fixed tab bar
    const occluded = await mobile.evaluate(`(function () {
      window.scrollTo(0, document.body.scrollHeight);
      var bar = document.querySelector('nav[aria-label="Primary"]');
      if (!bar) return 'NO_TAB_BAR';
      var barTop = bar.getBoundingClientRect().top;
      var els = document.querySelectorAll('button, a, input, select, textarea');
      for (var i = 0; i < els.length; i++) {
        var el = els[i];
        if (bar.contains(el)) continue;
        var r = el.getBoundingClientRect();
        if (r.width === 0 && r.height === 0) continue;
        var mid = r.top + r.height / 2;
        if (mid > barTop && r.top < window.innerHeight && r.bottom > 0) {
          return (el.tagName + ' ' + (el.textContent || '').trim()).slice(0, 40);
        }
      }
      return null;
    })()`);
    if (occluded) {
      throw new Error(`${route}: "${occluded}" sits under the tab bar`);
    }
    console.log(`  [✓] ${route}`);
  }
  await mobile.close();
}

async function main() {
  console.log('\n=== Navigation & Page Shell Test ===');
  const browser = await launchBrowser();
  const page = await browser.newPage({
    viewport: { width: 375, height: 812 }, isMobile: true, hasTouch: true,
  });

  try {
    console.log('\n1. Authenticating...');
    await authenticateForDev(page, `e2e-navigation-${Date.now()}@localhost`);

    await testTabBar(page);
    await testMorePage(page);
    await testLogHub(page);
    await page.close();
    await testShellInvariants(browser);

    console.log('\n=== Test Passed ===\n');
  } catch (error) {
    console.error('\n=== Test Failed ===');
    console.error(error);
    process.exit(1);
  } finally {
    await browser.close();
  }
}

main();
