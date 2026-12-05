import { expect, signIn, test } from './support';

// Asking the coach streams an answer into Coach's Ask your coach, a page in the sidebar (FR-WEB-07,
// D77). Claude is simulated here, so the answer is canned and costs nothing (TEST-STRATEGY §4.2).

test('a question to the coach gets a streamed answer', async ({ page, account }) => {
  await signIn(page, account);
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Coach' }).click();
  await page.getByRole('link', { name: 'Ask your coach' }).click();
  const input = page.getByPlaceholder('Ask about your progress, food or training…');
  await input.fill('How am I going this week?');
  await input.press('Enter');

  const talk = page.getByRole('region', { name: 'Questions and answers' });
  await expect(talk.getByText('How am I going this week?')).toBeVisible();
  await expect(talk.getByText(/simulated reply/i).first()).toBeVisible({ timeout: 20_000 });
});
