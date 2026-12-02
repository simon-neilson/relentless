import { call, expect, signIn, test } from './support';

// A choice in Settings is saved to the account, so it holds after a reload and on the phone.

test('changing units in Settings is saved to the account', async ({ page, request, account }) => {
  await signIn(page, account, '/you/settings');

  await page.getByRole('radio', { name: 'Imperial' }).click();
  await expect(page.getByRole('radio', { name: 'Imperial' })).toBeChecked();
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByText('Saved', { exact: true })).toBeVisible();

  await expect
    .poll(async () => ((await call(request, account, 'GET', '/api/v1/me')) as { units: string }).units)
    .toBe('IMPERIAL');
  await page.reload();
  await expect(page.getByRole('radio', { name: 'Imperial' })).toBeChecked();
});
