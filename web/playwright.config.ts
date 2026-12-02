import { defineConfig, devices } from '@playwright/test';

// Journeys through the web app in a real browser, against the end-to-end stack: the API image with
// the e2e profile, a throwaway Postgres, and simulated Claude (TEST-STRATEGY §5.4). Start the stack
// with e2e/compose.yml, or run the API jar with the e2e profile, then `npm run e2e`.
export default defineConfig({
  testDir: 'e2e',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  // No retries: a flaky journey is fixed or deleted, never retried until green (TEST-STRATEGY §6).
  retries: 0,
  workers: process.env.CI ? 2 : undefined,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:8080',
    locale: 'en-AU',
    timezoneId: 'Australia/Melbourne',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    { name: 'chromium', use: { ...devices['Desktop Chrome'], viewport: { width: 1440, height: 900 } } },
  ],
});
