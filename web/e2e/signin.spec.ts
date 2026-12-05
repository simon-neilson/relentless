import { expect, signIn, test } from './support';

// Signing in, finding your way round, and signing out (FR-WEB-02, FR-WEB-03, FR-WEB-11).

test('a signed-in visit reaches every area, and signing out ends it', async ({ page, account }) => {
  await signIn(page, account);

  // Every environment but production says Claude is simulated (TEST-STRATEGY §4.2).
  await expect(page.getByRole('note')).toContainText('Simulated AI');

  const nav = page.getByRole('navigation', { name: 'Main' });
  for (const [link, heading] of [
    ['Goals', 'Goals'],
    ['Everything else', 'Everything else'],
    ['Log', 'Log'],
    ['Coach', 'Coach'],
    ['About you', 'About you'],
    ['History', 'History'],
    ['Settings', 'Settings'],
    ['Today', /\w{3} \d{1,2} \w{3}/],
  ] as const) {
    await nav.getByRole('link', { name: link, exact: true }).click();
    await expect(page.getByRole('heading', { level: 1 })).toHaveText(heading);
  }

  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Signed out');
  await expect(page.getByRole('navigation', { name: 'Main' })).toHaveCount(0);

  // The cookie went with the session, so coming back asks to sign in again.
  await page.reload();
  await expect(page.getByRole('navigation', { name: 'Main' })).toHaveCount(0);
});

test('without a session the app asks you to sign in', async ({ page }) => {
  await page.goto('/trends');

  await expect(page.getByRole('navigation', { name: 'Main' })).toHaveCount(0);
  await expect(page.getByText(/sign in/i).first()).toBeVisible();
});
