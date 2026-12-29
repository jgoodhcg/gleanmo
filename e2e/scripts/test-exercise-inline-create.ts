// Creating a missing exercise from the workout screen, at phone width.
//
// Every place the screen picks an exercise (log form, add-line fragment,
// edit-line fragment) must create in place: typed set fields survive, the new
// exercise ends up selected, and the line saves against it.
//
// Usage: npm run test:exercise-inline-create

import { expect, Locator, Page } from '@playwright/test';
import { launchBrowser } from './browser.js';
import { authenticateForDev } from './auth.js';

const BASE_URL = process.env.BASE_URL || 'http://localhost:8080';

async function captureScreenshot(page: Page, name: string) {
  const phase = process.env.SCREENSHOT_PHASE;
  const prefix = phase ? `${phase}-` : '';
  await page.screenshot({ path: `screenshots/${prefix}exercise-inline-create-${name}.png` });
}

async function press(page: Page, name: string) {
  await page.getByRole('button', { name, exact: true }).click();
  await page.waitForLoadState('networkidle');
}

const labelInput = (form: Locator) => form.locator('[name="exercise/label"]');
const selected = (form: Locator) => form.locator('select[name$="exercise-id"] option:checked');

async function openMiniForm(form: Locator) {
  const trigger = form.getByRole('button', { name: '+ New exercise', exact: true });
  // Phone touch target (.interface-design/system.md, Density).
  expect((await trigger.boundingBox())!.height).toBeGreaterThanOrEqual(44);
  await trigger.click();
  await expect(labelInput(form)).toBeVisible();
}

async function fillSet(form: Locator, reps: string) {
  await form.locator('[name="reps"]').fill(reps);
  await form.locator('[name="weight"]').fill('42.5');
  await form.locator('[data-unit-btn="kg"]').click();
  await form.locator('[name="distance"]').fill('30');
  await form.locator('[data-unit-btn="meters"]').click();
}

async function expectSet(form: Locator, exercise: string, reps: string) {
  await expect(selected(form)).toHaveText(exercise);
  await expect(labelInput(form)).toHaveCount(0);
  await expect(form.locator('[name="reps"]')).toHaveValue(reps);
  await expect(form.locator('[name="weight"]')).toHaveValue('42.5');
  await expect(form.locator('[name="weight-unit"]')).toHaveValue('kg');
  await expect(form.locator('[name="distance"]')).toHaveValue('30');
  await expect(form.locator('[name="distance-unit"]')).toHaveValue('meters');
}

async function expectNoHorizontalOverflow(page: Page) {
  expect(await page.evaluate(
    () => document.documentElement.scrollWidth <= document.documentElement.clientWidth
  )).toBe(true);
}

async function main() {
  const browser = await launchBrowser();
  const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
  page.setDefaultTimeout(15000);
  const setCard = (n: number) => page.locator(`[data-set-n="${n}"]`);

  try {
    await authenticateForDev(page, `e2e-exercise-inline-create-${Date.now()}@localhost`);
    await page.goto(`${BASE_URL}/app/exercise/session`, { waitUntil: 'networkidle' });
    await press(page, 'Start session');
    await press(page, 'Start set');

    // With no exercises there is no form yet: create reloads into one.
    const card = page.locator('#wk-form-card');
    await openMiniForm(card);
    await labelInput(card).fill('First movement');
    await labelInput(card).press('Enter');
    const logForm = page.locator('#wk-line-form');
    await expect(selected(logForm)).toHaveText('First movement');
    await page.waitForLoadState('networkidle');
    await logForm.locator('[name="reps"]').fill('8');
    await press(page, 'Log set');
    console.log('  [✓] First-ever exercise created from the empty state');

    // Log form, Enter: must create, not log the set against the old exercise.
    await press(page, 'Start set');
    await fillSet(logForm, '9');
    await openMiniForm(logForm);
    await expectNoHorizontalOverflow(page);
    await captureScreenshot(page, '01-log-form-open');

    await labelInput(logForm).press('Enter');
    await expect(logForm.getByText('must not be blank')).toBeVisible();
    await expect(page.getByText('SET 2 · RECORDING')).toBeVisible();

    await labelInput(logForm).fill('Second movement');
    await labelInput(logForm).press('Enter');
    await expectSet(logForm, 'Second movement', '9');
    await expect(page.getByText('SET 2 · RECORDING')).toBeVisible();
    await captureScreenshot(page, '02-log-form-created');
    await press(page, 'Log set');
    await expect(setCard(2)).toContainText('Second movement');
    await expect(setCard(2)).toContainText('9 × 42.5 kg');
    console.log('  [✓] Log form: Enter creates, set survives and logs against it');

    // Add-line fragment, Create button. A double tap writes one exercise.
    await setCard(1).getByRole('button', { name: '+ Add exercise' }).click();
    const addForm = setCard(1).locator('[data-line-form]');
    await fillSet(addForm, '11');
    await openMiniForm(addForm);
    await labelInput(addForm).fill('Third movement');
    await addForm.getByRole('button', { name: 'Create', exact: true }).dblclick();
    await expectSet(addForm, 'Third movement', '11');
    await page.waitForLoadState('networkidle');
    await expect(
      addForm.locator('select[name$="exercise-id"] option', { hasText: 'Third movement' })
    ).toHaveCount(1);
    await expectNoHorizontalOverflow(page);
    await captureScreenshot(page, '03-add-line-created');

    // Recall-on-select still works on the select that create swapped in.
    await addForm.locator('select[name$="exercise-id"]').evaluate((node) => {
      const select = node as HTMLSelectElement;
      select.value = Array.from(select.options)
        .find((o) => o.text === 'First movement')!.value;
      select.dispatchEvent(new Event('change', { bubbles: true }));
    });
    await expect(addForm.locator('[name="reps"]')).toHaveValue('8');
    console.log('  [✓] Recall still works after a create');

    await fillSet(addForm, '11');
    await openMiniForm(addForm);
    await labelInput(addForm).fill('Fourth movement');
    await labelInput(addForm).press('Enter');
    await expectSet(addForm, 'Fourth movement', '11');
    await press(page, 'Add to set');
    await expect(setCard(1)).toContainText('Fourth movement');
    await expect(setCard(1)).toContainText('11 × 42.5 kg');
    console.log('  [✓] Add-line fragment');

    // Edit-line fragment.
    await setCard(2).getByText('Second movement', { exact: true }).click();
    const editForm = setCard(2).locator('[data-line-form]');
    await fillSet(editForm, '13');
    await openMiniForm(editForm);
    await labelInput(editForm).fill('Fifth movement');
    await labelInput(editForm).press('Enter');
    await expectSet(editForm, 'Fifth movement', '13');
    await expectNoHorizontalOverflow(page);
    await captureScreenshot(page, '04-edit-line-created');
    await press(page, 'Save');
    await expect(setCard(2)).toContainText('Fifth movement');
    await expect(setCard(2)).toContainText('13 × 42.5 kg');
    await expect(setCard(2)).not.toContainText('Second movement');
    console.log('  [✓] Edit-line fragment');

    // A reload would show a duplicate the swapped-in select could not.
    await page.goto(`${BASE_URL}/app/exercise/session`, { waitUntil: 'networkidle' });
    const labels = await page.locator('#wk-line-form select[name="exercise-id"] option')
      .allTextContents();
    expect(labels.map((l) => l.trim()).sort()).toEqual([
      'Fifth movement', 'First movement', 'Fourth movement', 'Second movement', 'Third movement',
    ]);
    console.log('  [✓] No duplicate exercises');
    console.log('Workout inline-create E2E passed');
  } catch (error) {
    await page.screenshot({ path: 'screenshots/exercise-inline-create-error.png', fullPage: true });
    throw error;
  } finally {
    await browser.close();
  }
}

main();
