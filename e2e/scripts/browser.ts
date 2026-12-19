import { chromium, Browser, LaunchOptions } from '@playwright/test';

// The app's theme defaults to 'auto', which follows prefers-color-scheme, and
// Playwright emulates 'light' unless told otherwise. Dark is how the app is
// actually used, so every context this browser opens defaults to it.
// E2E_COLOR_SCHEME=light flips the whole run; a test that needs a specific
// scheme still passes colorScheme or calls page.emulateMedia itself.
const COLOR_SCHEME = (process.env.E2E_COLOR_SCHEME === 'light' ? 'light' : 'dark') as
  | 'light'
  | 'dark';

/** Launch Chromium (headless by default) with dark-scheme contexts. */
export async function launchBrowser(options: LaunchOptions = {}): Promise<Browser> {
  const browser = await chromium.launch({ headless: true, ...options });
  const newContext = browser.newContext.bind(browser);
  browser.newContext = (opts = {}) => newContext({ colorScheme: COLOR_SCHEME, ...opts });
  const newPage = browser.newPage.bind(browser);
  browser.newPage = (opts = {}) => newPage({ colorScheme: COLOR_SCHEME, ...opts });
  return browser;
}
