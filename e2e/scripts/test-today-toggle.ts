// E2E test for Today toggle on Focus page
// Usage: npm run test:today-toggle
//
// This test:
// 1. Creates a test task
// 2. Navigates to Focus page filtered to that task
// 3. Toggles Today on (focus-today form) and confirms the remove-from-today form replaces it
// 4. Toggles Today off (remove-from-today form) and confirms focus-today returns
// 5. Takes screenshots for visual validation

import { Locator, Page, expect } from '@playwright/test';
import { launchBrowser } from './browser.js';
import { authenticateForDev } from './auth.js';

const BASE_URL = process.env.BASE_URL || 'http://localhost:8080';

async function captureScreenshot(page: Page, name: string) {
  const phase = process.env.SCREENSHOT_PHASE;
  const prefix = phase ? `${phase}-` : '';
  const filepath = `screenshots/${prefix}today-toggle-${name}.png`;
  await page.screenshot({ path: filepath });
  console.log(`  [screenshot] ${filepath}`);
}

async function createTestTask(page: Page, label: string, email: string) {
  await authenticateForDev(page, email);

  await page.goto(`${BASE_URL}/app/crud/form/task/new`);
  await page.waitForLoadState('networkidle');

  const taskForm = page.locator('#task-new-form');
  await taskForm.waitFor({ state: 'visible', timeout: 10000 });

  const labelInput = taskForm.locator('input.form-input').first();
  await labelInput.fill(label);

  const stateSelect = taskForm.locator('select[name="task/state"]');
  await stateSelect.selectOption('now');

  await taskForm.evaluate((form: HTMLFormElement) => {
    form.setAttribute('action', form.getAttribute('hx-post') || '/app/crud/task');
    form.setAttribute('method', 'POST');
  });

  await taskForm.evaluate((form: HTMLFormElement) => form.submit());
  await page.waitForLoadState('networkidle');
  await page.waitForTimeout(500);
  console.log(`  [+] Created task "${label}"`);
}

async function taskRowForLabel(page: Page, label: string) {
  return page.locator('.bg-dark-surface', { has: page.locator(`a:has-text("${label}")`) });
}

// Today actions are selected by their form's action suffix rather than by
// icon or label text, so restyling the button can't break the test.
function todayButton(scope: Locator, action: 'focus-today' | 'remove-from-today') {
  return scope.locator(`form[action$="/${action}"] button`).first();
}

async function toggleTodayButton(page: Page, label: string, action: 'focus-today' | 'remove-from-today') {
  const taskRow = await taskRowForLabel(page, label);
  const button = todayButton(taskRow, action);
  await expect(button).toBeVisible({ timeout: 10000 });
  await button.click();
  await page.waitForTimeout(500);
}

async function main() {
  console.log('\n=== Today Toggle Test ===\n');

  const browser = await launchBrowser();
  const page = await browser.newPage({ viewport: { width: 1280, height: 720 } });

  try {
    const testEmail = 'e2e-toggle-test@localhost';
    const taskLabel = `Toggle Test Task ${Date.now()}`;

    console.log('1. Creating test task...');
    await createTestTask(page, taskLabel, testEmail);

    console.log('\n2. Navigating to Focus page...');
    const searchParam = encodeURIComponent(taskLabel);
    await authenticateForDev(page, testEmail);
    await page.goto(`${BASE_URL}/app/task/focus?state=now&search=${searchParam}`);
    await page.waitForLoadState('networkidle');

    const taskRow = await taskRowForLabel(page, taskLabel);
    await expect(taskRow).toBeVisible({ timeout: 10000 });
    await captureScreenshot(page, '01-before-toggle');

    console.log('\n3. Toggling on (focus-today -> remove-from-today)...');
    await toggleTodayButton(page, taskLabel, 'focus-today');
    await expect(todayButton(taskRow, 'remove-from-today')).toBeVisible({ timeout: 10000 });
    await captureScreenshot(page, '02-after-toggle-on');

    console.log('\n4. Toggling off (remove-from-today -> focus-today)...');
    await toggleTodayButton(page, taskLabel, 'remove-from-today');
    await expect(todayButton(taskRow, 'focus-today')).toBeVisible({ timeout: 10000 });
    await captureScreenshot(page, '03-after-toggle-off');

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
