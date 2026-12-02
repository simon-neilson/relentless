import { call, expect, signIn, test } from './support';

// A change made anywhere shows in History, and Undo there puts it back (FR-HIST-01, FR-HIST-02).

function today(): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Australia/Melbourne' }).format(new Date());
}

test('a reading logged on the phone can be undone from History on the web', async ({
  page,
  request,
  account,
}) => {
  await call(request, account, 'POST', '/api/v1/entries', {
    description: 'Logged on the phone',
    entries: [
      {
        kind: 'MEASUREMENT',
        occurredOn: today(),
        time: '07:30',
        measurement: { typeKey: 'weight', value: 81.4 },
      },
    ],
  });

  await signIn(page, account, '/you/history');
  await page.getByRole('button', { name: /Logged on the phone/ }).click();
  await page.getByRole('button', { name: 'Undo', exact: true }).click();

  await expect(page.getByText('Undone', { exact: true }).first()).toBeVisible();
  const entries = (await call(request, account, 'GET', `/api/v1/entries?from=${today()}&to=${today()}`)) as {
    entries: { deleted?: boolean }[];
  };
  expect(entries.entries.filter((e) => !e.deleted)).toHaveLength(0);
});
