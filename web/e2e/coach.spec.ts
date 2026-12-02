import { expect, signIn, test } from './support';

// Asking the coach streams an answer into the side panel (FR-WEB-06). Claude is simulated here, so
// the answer is canned and costs nothing (TEST-STRATEGY §4.2).

test('a question to the coach gets a streamed answer', async ({ page, account }) => {
  await signIn(page, account);
  const panel = page.getByRole('complementary');
  // The panel opens on the Log (FR-WEB-07), so the journey picks the Coach tab first.
  await panel.getByRole('radio', { name: 'Coach' }).click();
  await panel.getByPlaceholder('Ask your coach…').fill('How am I going this week?');
  await panel.getByPlaceholder('Ask your coach…').press('Enter');

  await expect(panel.getByText('How am I going this week?')).toBeVisible();
  await expect(panel.getByText(/simulated reply/i).first()).toBeVisible({ timeout: 20_000 });
});
