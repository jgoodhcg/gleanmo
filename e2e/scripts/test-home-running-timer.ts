// E2E test for the home overview's "Running now" strip.
//
// The elapsed time used to be rendered server-side and then sat frozen at
// whatever it was when the fragment loaded (roadmap/008-backlog.md, "Home Page
// Active Timers Don't Tick"). It now ticks client-side off data-epoch-ms, so
// this test asserts the number actually advances — a regression here is
// invisible in a screenshot, which is why it needs a test.
//
// Usage: npm run test:home-running-timer

import { Page, Locator, expect } from '@playwright/test';
import { launchBrowser } from './browser.js';
import { authenticateForDev } from './auth.js';

const BASE_URL = process.env.BASE_URL || 'http://localhost:8080';

async function captureScreenshot(page: Page, name: string) {
  const phase = process.env.SCREENSHOT_PHASE;
  const prefix = phase ? `${phase}-` : '';
  const filepath = `screenshots/${prefix}home-running-timer-${name}.png`;
  await page.screenshot({ path: filepath });
  console.log(`  [screenshot] ${filepath}`);
}

async function submitHtmxForm(form: Locator, fallbackAction: string) {
  await form.evaluate((node: HTMLElement, action: string) => {
    const formEl = node as HTMLFormElement;
    formEl.setAttribute('action', formEl.getAttribute('hx-post') || action);
    formEl.setAttribute('method', 'POST');
  }, fallbackAction);
  await form.evaluate((node: HTMLElement) => (node as HTMLFormElement).submit());
}

async function main() {
  console.log('\n=== Home Running-Timer Tick Test ===\n');

  const browser = await launchBrowser();
  const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });

  try {
    const email = `e2e-home-timer-${Date.now()}@localhost`;
    const projectLabel = `Home Tick Test ${Date.now()}`;

    console.log('1. Creating project...');
    await authenticateForDev(page, email);
    await page.goto(`${BASE_URL}/app/crud/form/project/new`);
    await page.waitForLoadState('networkidle');
    const form = page.locator('#project-new-form');
    await expect(form).toBeVisible({ timeout: 10000 });
    await form.locator('input[name="project/label"]').fill(projectLabel);
    await submitHtmxForm(form, '/app/crud/project');
    await page.waitForLoadState('networkidle');
    await page.waitForTimeout(300);
    console.log(`  [+] Created project "${projectLabel}"`);

    console.log('\n2. Starting a timer...');
    await page.goto(`${BASE_URL}/app/timer/project-log`);
    await page.waitForLoadState('networkidle');
    const startButton = page.locator('button:has-text("Start Timer")').first();
    await expect(startButton).toBeVisible({ timeout: 10000 });
    await startButton.click();
    await page.waitForLoadState('networkidle');
    console.log('  [✓] Timer running');

    console.log('\n3. Loading Home...');
    await page.goto(`${BASE_URL}/app`);
    await page.waitForLoadState('networkidle');
    await expect(page.locator('text=Running now').first()).toBeVisible({ timeout: 15000 });
    await expect(page.locator(`text=${projectLabel}`).first()).toBeVisible({ timeout: 10000 });
    await captureScreenshot(page, '01-running-now');

    const elapsed = page.locator('[data-epoch-ms]').first();
    await expect(elapsed).toBeVisible({ timeout: 10000 });

    console.log('\n4. Verifying the elapsed time ticks...');
    const first = (await elapsed.textContent())?.trim() ?? '';
    console.log(`  [i] t=0:  "${first}"`);

    if (!first || first === '…') {
      throw new Error(
        `Elapsed never rendered (still "${first}") — the tick script did not run.`
      );
    }

    // The "session" format is seconds under a minute, so ~3s is enough to see
    // the value move without making the test slow.
    await page.waitForTimeout(3500);
    const second = (await elapsed.textContent())?.trim() ?? '';
    console.log(`  [i] t=3s: "${second}"`);

    if (first === second) {
      throw new Error(
        `Elapsed time is frozen at "${first}" — it should advance every second.`
      );
    }
    console.log('  [✓] Elapsed time advanced');
    await captureScreenshot(page, '02-after-tick');

    // Workout and bouldering sessions have their own screens rather than a
    // Timers page section, so the strip has to find them separately
    // (roadmap/008-backlog.md, "Running Workouts Missing From Home").
    console.log('\n5. Starting a workout and a bouldering session...');
    const stamp = Date.now();
    const workoutLocation = `Home Strip Gym ${stamp}`;
    const boulderGym = `Home Strip Wall ${stamp}`;
    await page.goto(`${BASE_URL}/app/exercise/session`, { waitUntil: 'networkidle' });
    await page.locator('[name="location"]').fill(workoutLocation);
    await page.getByRole('button', { name: 'Start session', exact: true }).click();
    await page.waitForLoadState('networkidle');
    await page.goto(`${BASE_URL}/app/boulder/session`, { waitUntil: 'networkidle' });
    await page.locator('[name="gym"]').fill(boulderGym);
    await page.getByRole('button', { name: 'Start session', exact: true }).click();
    await page.waitForLoadState('networkidle');

    console.log('\n6. Checking both sessions on the home strip...');
    await page.goto(`${BASE_URL}/app`);
    await page.waitForLoadState('networkidle');
    await expect(page.locator('text=Running now').first()).toBeVisible({ timeout: 15000 });
    await expect(page.locator('text=3 active').first()).toBeVisible({ timeout: 10000 });
    const workoutCard = page.locator('a[href="/app/exercise/session"]', { hasText: workoutLocation });
    const boulderCard = page.locator('a[href="/app/boulder/session"]', { hasText: boulderGym });
    await expect(workoutCard).toBeVisible({ timeout: 10000 });
    await expect(boulderCard).toBeVisible({ timeout: 10000 });
    console.log('  [✓] Workout and bouldering sessions shown, linking to their screens');
    await captureScreenshot(page, '03-sessions');

    await workoutCard.click();
    await page.waitForLoadState('networkidle');
    if (!page.url().includes('/app/exercise/session')) {
      throw new Error(`Workout card led to ${page.url()}, not the workout screen.`);
    }
    await expect(page.getByText(workoutLocation, { exact: true })).toBeVisible();
    console.log('  [✓] Workout card opens the running session');

    console.log('\n7. Checking the Timers page does not list them...');
    await page.goto(`${BASE_URL}/app/timers`, { waitUntil: 'networkidle' });
    await expect(page.locator(`text=${projectLabel}`).first()).toBeVisible({ timeout: 10000 });
    for (const text of [workoutLocation, boulderGym]) {
      if (await page.locator(`text=${text}`).count() > 0) {
        throw new Error(`Timers page lists "${text}"; sessions belong only on home.`);
      }
    }
    console.log('  [✓] Timers page unchanged');

    console.log('\n7b. Stopping the timer log directly from Home...');
    await page.goto(`${BASE_URL}/app`, { waitUntil: 'networkidle' });
    const stopButtons = page.locator('a[aria-label^="End session:"]');
    await expect(stopButtons).toHaveCount(1);
    const projectStopBtn = page.getByRole('link', { name: `End session: ${projectLabel}` });
    await expect(projectStopBtn).toBeVisible();
    await projectStopBtn.click();
    await page.waitForLoadState('networkidle');
    await expect(page).toHaveURL(`${BASE_URL}/app`);
    await expect(page.locator('text=2 active').first()).toBeVisible({ timeout: 10000 });
    await expect(page.locator(`text=${projectLabel}`)).toHaveCount(0);
    console.log('  [✓] One-click stop ended the timer log and returned to Home');

    // A second browser context sharing the session stands in for another device. Its
    // Home must follow timers started and stopped elsewhere without a reload:
    // the strip refreshes when the tab becomes visible again (and every 30s).
    console.log('\n7c. Following changes made on another device...');
    const otherContext = await browser.newContext({ viewport: { width: 1280, height: 900 } });
    await otherContext.addCookies(await page.context().cookies());
    const other = await otherContext.newPage();
    await other.goto(`${BASE_URL}/app`, { waitUntil: 'networkidle' });
    await expect(other.locator('text=2 active').first()).toBeVisible({ timeout: 10000 });
    const refreshOther = () =>
      other.evaluate(() => document.dispatchEvent(new Event('visibilitychange')));

    await page.goto(`${BASE_URL}/app/timer/project-log`, { waitUntil: 'networkidle' });
    await page.locator('button:has-text("Start Timer")').first().click();
    await page.waitForLoadState('networkidle');
    await refreshOther();
    await expect(other.locator('text=3 active').first()).toBeVisible({ timeout: 10000 });
    await expect(other.locator(`text=${projectLabel}`).first()).toBeVisible();
    console.log('  [✓] Timer started elsewhere appeared');

    const otherElapsed = other.locator('[data-epoch-ms]').first();
    const before = (await otherElapsed.textContent())?.trim() ?? '';
    await other.waitForTimeout(2500);
    const after = (await otherElapsed.textContent())?.trim() ?? '';
    if (!after || after === '…' || after === before) {
      throw new Error(`Elapsed did not tick after refresh ("${before}" -> "${after}").`);
    }
    console.log('  [✓] Refreshed strip still ticks');

    await page.goto(`${BASE_URL}/app`, { waitUntil: 'networkidle' });
    await page.getByRole('link', { name: `End session: ${projectLabel}` }).click();
    await page.waitForLoadState('networkidle');
    await refreshOther();
    await expect(other.locator('text=2 active').first()).toBeVisible({ timeout: 10000 });
    await expect(other.locator(`text=${projectLabel}`)).toHaveCount(0);
    console.log('  [✓] Timer stopped elsewhere disappeared');
    await otherContext.close();

    console.log('\n8. Checking the timeline at 320px...');
    await page.setViewportSize({ width: 320, height: 720 });
    await page.emulateMedia({ colorScheme: 'dark' });
    await page.goto(`${BASE_URL}/app/timeline`);
    const timeline = page.locator('section').filter({
      has: page.getByRole('heading', { name: 'Activity timeline', exact: true }),
    });
    const day = timeline.getByRole('heading', { level: 3 }).first();
    await expect(day.locator('span').first()).toHaveCSS('color', 'rgb(154, 148, 139)');
    await expect(day.locator('span').last()).toHaveCSS('color', 'rgb(155, 155, 255)');
    await expect(timeline.locator('time').first()).toHaveCSS('color', 'rgb(155, 155, 255)');
    await expect(timeline.getByRole('button')).toHaveCount(0);
    await expect(timeline.locator('details')).toHaveCount(0);
    await expect(timeline.locator('[data-etype="exercise-session"]')).toBeVisible();
    await expect(timeline.locator('[data-etype="boulder-session"]')).toBeVisible();
    await expect(page.locator('.sd-clock .sd-date')).toBeVisible();
    await expect(page.locator('.sd-clock .sd-date')).toHaveText(/[A-Z]{3} \d{1,2} [A-Z]{3}/);
    await expect(page.locator('.sd-clock .sd-time')).toHaveText(/\d{2}:\d{2}/);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320);

    console.log('\n=== Test Passed ===\n');
  } catch (error) {
    console.error('\n=== Test Failed ===');
    console.error(error);
    await captureScreenshot(page, 'error-state');
    process.exit(1);
  } finally {
    await browser.close();
  }
}

main();
