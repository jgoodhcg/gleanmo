// E2E smoke test: basic regression check across key pages
// Usage: npm run test:smoke
//
// Verifies that major pages load without errors:
// 1. Home shortcuts and the timeline page (with HTMX lazy-loaded fragments)
// 2. Today page
// 3. Task Focus page
// 4. CRUD list pages (tasks, habits, projects)
// 5. CRUD new form pages
// 6. Sidebar renders on each page

import { Page, expect } from '@playwright/test';
import { launchBrowser } from './browser.js';
import { authenticateForDev } from './auth.js';

const BASE_URL = process.env.BASE_URL || 'http://localhost:8080';

async function captureScreenshot(page: Page, name: string) {
  const phase = process.env.SCREENSHOT_PHASE;
  const prefix = phase ? `${phase}-` : '';
  const filepath = `screenshots/${prefix}smoke-${name}.png`;
  await page.screenshot({ path: filepath });
  console.log(`  [screenshot] ${filepath}`);
}

/** Collect any console errors during page load. */
function trackConsoleErrors(page: Page): string[] {
  const errors: string[] = [];
  page.on('console', (msg) => {
    if (msg.type() === 'error') errors.push(msg.text());
  });
  return errors;
}

/** Assert the sidebar is present and has expected nav links.
 *  Scoped to #sidebar: these hrefs also appear in the mobile tab bar
 *  (shared/primary-surfaces), so an unscoped locator matches twice. */
async function assertSidebar(page: Page, label: string) {
  const sidebar = page.locator('#sidebar');
  await expect(sidebar.locator('a[href="/app/task/today"]')).toBeVisible({ timeout: 5000 });
  await expect(sidebar.locator('a[href="/app"]')).toBeVisible({ timeout: 5000 });
  console.log(`  + sidebar OK (${label})`);
}

/** Assert the mobile tab bar renders the primary surfaces. */
async function assertTabBar(page: Page, label: string) {
  const bar = page.locator('nav[aria-label="Primary"]');
  const count = await bar.locator('a, button').count();
  if (count !== 5) {
    throw new Error(`Tab bar should expose 5 primary surfaces, found ${count} (${label})`);
  }
  console.log(`  + tab bar OK (${label})`);
}

/** Load a page, assert no HTTP errors, return console errors. */
async function loadPage(page: Page, path: string, label: string): Promise<string[]> {
  const errors = trackConsoleErrors(page);
  const response = await page.goto(`${BASE_URL}${path}`, { waitUntil: 'networkidle' });
  expect(response?.status()).toBeLessThan(400);
  console.log(`  + ${label}: ${response?.status()} OK`);
  return errors;
}

async function main() {
  console.log('\n=== Smoke Test ===\n');

  const browser = await launchBrowser();
  const page = await browser.newPage({ viewport: { width: 1280, height: 720 } });

  try {
    const testEmail = 'e2e-smoke@localhost';
    await authenticateForDev(page, testEmail);

    // ── 1. Home: shortcuts, running now, pinned goals ──
    console.log('1. Home page (shortcuts with deferred pinned goals)...');
    await loadPage(page, '/app', 'home');
    await assertSidebar(page, 'home');
    await assertTabBar(page, 'home');

    const main = page.locator('#side-bar-page-content');
    for (const href of ['/app/exercise/session', '/app/crud/form/project-log/new',
                        '/app/crud/form/habit-log/new', '/app/crud/form/medication-log/new']) {
      await expect(main.locator(`a[href="${href}"]`)).toBeVisible();
    }
    console.log('  + Most-used log shortcuts shown');
    // The shell's loader fills the pinned-goals region from /app?full=1.
    await expect(page.locator('[data-deferred-pending]')).toHaveCount(0, { timeout: 15000 });
    console.log('  + Deferred regions loaded');
    // The old log hub now lands on Home.
    const logHub = await page.request.get(`${BASE_URL}/app/log`, { maxRedirects: 0 });
    expect(logHub.status()).toBe(303);
    expect(logHub.headers()['location']).toMatch(/\/app$/);
    console.log('  + /app/log redirects to Home');
    // The full page stands alone, pinned goals and all.
    const homeFull = await page.request.get(`${BASE_URL}/app?full=1`);
    expect(homeFull.status()).toBe(200);
    const homeHtml = await homeFull.text();
    expect(homeHtml).toContain('id="home-pinned-goals"');
    expect(homeHtml).not.toContain('Entries today');
    console.log('  + Full home page: 200');
    // A goal page for a goal the user does not have falls back to the list.
    const missingGoal = await page.request.get(`${BASE_URL}/app/goal/${crypto.randomUUID()}`,
                                               { maxRedirects: 0 });
    expect(missingGoal.status()).toBe(303);
    expect(missingGoal.headers()['location']).toMatch(/\/app\/goals$/);
    console.log('  + Missing goal page redirects to the list');
    await captureScreenshot(page, '01-home');

    // ── 1b. Timeline (formerly Home) ──
    console.log('\n1b. Timeline page (HTMX deferred)...');
    await loadPage(page, '/app/timeline', 'timeline');
    await assertTabBar(page, 'timeline');
    await expect(page.locator('#overview-recent')).toBeVisible({ timeout: 15000 });
    await expect(page.locator('[data-deferred-pending]')).toHaveCount(0, { timeout: 15000 });
    await expect(page.locator('text=Activity timeline').first()).toBeVisible();
    console.log('  + Timeline loaded');
    await captureScreenshot(page, '10-timeline');

    // ── 2. Today page ──
    console.log('\n2. Today page...');
    await loadPage(page, '/app/task/today', 'today');
    await assertSidebar(page, 'today');
    await expect(page.locator('h1:has-text("Today")')).toBeVisible({ timeout: 5000 });
    await expect(page.locator('#today-quick-add')).toBeVisible({ timeout: 5000 });
    await captureScreenshot(page, '02-today');

    // ── 3. Task Focus page ──
    console.log('\n3. Task Focus page...');
    await loadPage(page, '/app/task/focus', 'task-focus');
    await assertSidebar(page, 'task-focus');
    await captureScreenshot(page, '03-task-focus');

    // ── 4. CRUD list pages ──
    const crudEntities = [
      { path: '/app/crud/task', label: 'tasks' },
      { path: '/app/crud/habit', label: 'habits' },
      { path: '/app/crud/project', label: 'projects' },
      { path: '/app/crud/habit-log', label: 'habit-logs' },
      { path: '/app/crud/meditation-log', label: 'meditation-logs' },
      { path: '/app/crud/book', label: 'books' },
      { path: '/app/crud/reading-log', label: 'reading-logs' },
      { path: '/app/crud/symptom-episode', label: 'symptom-episodes' },
      { path: '/app/crud/symptom-log', label: 'symptom-logs' },
      { path: '/app/crud/mood-log', label: 'mood-logs' },
      { path: '/app/crud/exercise', label: 'exercises' },
      { path: '/app/crud/exercise-session', label: 'exercise-sessions' },
      { path: '/app/crud/exercise-line', label: 'exercise-lines' },
      { path: '/app/crud/exercise-set', label: 'exercise-sets' },
      { path: '/app/crud/boulder-session', label: 'boulder-sessions' },
      { path: '/app/crud/boulder-attempt', label: 'boulder-attempts' },
      { path: '/app/crud/goal', label: 'goals' },
      { path: '/app/crud/life-event', label: 'life-events' },
    ];

    console.log('\n4. CRUD list pages...');
    for (const entity of crudEntities) {
      await loadPage(page, entity.path, entity.label);
    }
    await captureScreenshot(page, '04-crud-lists');

    // ── 5. CRUD new form pages ──
    const formPages = [
      { path: '/app/crud/form/task/new', label: 'new-task-form' },
      { path: '/app/crud/form/habit/new', label: 'new-habit-form' },
      { path: '/app/crud/form/project/new', label: 'new-project-form' },
      { path: '/app/crud/form/book/new', label: 'new-book-form' },
      { path: '/app/crud/form/symptom-log/new', label: 'new-symptom-log-form' },
      { path: '/app/crud/form/mood-log/new', label: 'new-mood-log-form' },
      { path: '/app/crud/form/exercise-set/new', label: 'new-exercise-set-form' },
      { path: '/app/crud/form/boulder-attempt/new', label: 'new-boulder-attempt-form' },
      { path: '/app/crud/form/life-event/new', label: 'new-life-event-form' },
      { path: '/app/goals/new', label: 'new-goal-editor' },
    ];

    console.log('\n5. CRUD new form pages...');
    for (const form of formPages) {
      await loadPage(page, form.path, form.label);
      // Verify the form is present
      const formEl = page.locator('form').first();
      await expect(formEl).toBeVisible({ timeout: 5000 });
    }
    await captureScreenshot(page, '05-crud-forms');

    await loadPage(page, '/app/crud/form/mood-log/new', 'valence default');
    const valence = page.locator('select[name="mood-log/valence"]');
    await expect(valence).toHaveAttribute('data-original-value', await valence.inputValue());
    await expect(valence).not.toHaveClass(/is-changed/);

    // ── 6. Calendar page ──
    console.log('\n6. Calendar page...');
    await loadPage(page, '/app/calendar/year', 'calendar-year');
    await assertSidebar(page, 'calendar-year');
    await captureScreenshot(page, '06-calendar');
    await page.getByRole('button', { name: /^Add event on/ }).first().click();
    await expect(page.locator('#bc-event-form').getByLabel('Label')).toBeVisible();
    await page.getByRole('button', { name: 'Close', exact: true }).click();
    await expect(page.locator('#bc-modal')).toBeHidden();

    // ── 6b. Life-in-weeks calendar (roadmap/113, experimental) ──
    console.log('\n6b. Life-in-weeks calendar...');
    await loadPage(page, '/app/calendar/life', 'calendar-life');
    await assertSidebar(page, 'calendar-life');
    await expect(page.locator('h1:has-text("Life in Weeks")')).toBeVisible({ timeout: 5000 });

    // ── 7. Reading-log timer page ──
    console.log('\n7. Reading-log timer page...');
    await loadPage(page, '/app/timer/reading-log', 'reading-log-timer');
    await assertSidebar(page, 'reading-log-timer');
    await captureScreenshot(page, '07-reading-log-timer');

    // ── 8. Workout screen ──
    console.log('\n8. Workout screen...');
    await loadPage(page, '/app/exercise/session', 'workout-screen');
    await assertSidebar(page, 'workout-screen');
    await captureScreenshot(page, '08-workout');

    // ── 9. Goals dashboard ──
    console.log('\n9. Goals dashboard...');
    await loadPage(page, '/app/goals', 'goals');
    await assertSidebar(page, 'goals');
    await expect(page.locator('h1:has-text("Goals")')).toBeVisible({ timeout: 5000 });
    await expect(page.locator('#sidebar a[href="/app/goals"]')).toHaveCount(1);
    await captureScreenshot(page, '09-goals');

    // Use the settings controls and verify the palette across a navigation.
    await loadPage(page, '/app/my-user', 'my-user');
    const settingsPath = new URL(page.url()).pathname + '/edit';
    await loadPage(page, settingsPath, 'appearance');
    await page.getByRole('button', { name: 'Ice', exact: true }).click();
    for (const [mode, width, height] of [['Light', 390, 844], ['Dark', 1280, 900]] as const) {
      await page.setViewportSize({ width, height });
      await loadPage(page, settingsPath, 'appearance');
      await page.getByRole('button', { name: mode, exact: true }).click();
      await loadPage(page, '/app/goals/new', 'Ice goal editor');
      await expect(page.locator('html')).toHaveAttribute('data-palette', 'ice');
      await expect(page.locator('html')).toHaveAttribute('data-theme', mode.toLowerCase());
      await expect(page.locator('.sd-brand')).toHaveCSS('background-color', 'rgb(95, 151, 255)');
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
      if (process.env.SCREENSHOT_PHASE === 'after') {
        await page.screenshot({ path: 'screenshots/spacedash-ice-goal-editor-' + mode.toLowerCase() + '.png' });
      }
    }

    console.log('\n10. Dedicated mobile More page...');
    await page.setViewportSize({ width: 390, height: 844 });
    await loadPage(page, '/app/task/today', 'mobile today');
    await expect(page.locator('#sidebar')).toBeHidden();
    const mobileNav = page.getByRole('navigation', { name: 'Primary' });
    const more = mobileNav.getByRole('link', { name: 'more' });
    await more.click();
    await expect(page).toHaveURL(/\/app\/more$/);
    await expect(page.getByRole('heading', { name: 'More', exact: true })).toBeVisible();
    await expect(more).toHaveAttribute('aria-current', 'page');
    const menu = page.getByRole('main').getByRole('navigation', { name: 'Menu' });
    await expect(menu.getByRole('link', { name: 'account' })).toBeVisible();
    await expect(menu.getByRole('button', { name: 'sign out' })).toBeVisible();
    await page.reload();
    await menu.getByRole('link', { name: 'goals', exact: true }).click();
    await expect(page).toHaveURL(/\/app\/goals$/);
    await page.goBack();
    await expect(more).toHaveAttribute('aria-current', 'page');

    console.log('\n=== Smoke Test Passed ===\n');
  } catch (error) {
    console.error('\n=== Smoke Test Failed ===');
    console.error(error);
    await captureScreenshot(page, 'error-state');
    process.exit(1);
  } finally {
    await browser.close();
  }
}

main();
