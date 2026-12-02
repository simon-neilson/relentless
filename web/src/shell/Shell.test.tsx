import { render, screen, within } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { splitMenu, usesBlocks, type SessionCategoryView } from '../features/train/sessionMenu';
import { signedInApi, testClient, type FakeApi } from '../test/fakeApi';
import { PanelProvider } from './panel';
import { Shell } from './Shell';

// Made-up categories: nothing here names one a person might have.
const item = (key: string, name: string) => ({
  categoryId: `cat-${key}`,
  key,
  name,
  icon: 'star',
  mainTypeId: `type-${key}`,
  mainTypeName: `${name} work`,
});

let server: FakeApi | undefined;
afterEach(() => server?.restore());

async function renderShell(categories: ReturnType<typeof item>[], at: string) {
  server = await signedInApi({
    'GET /api/v1/me': () => ({ email: 'someone@example.test' }),
    'GET /api/v1/me/access': () => ({ admin: false }),
    'GET /api/v1/session-categories/menu': () => ({ categories, arranged: true }),
  });
  const router = createMemoryRouter(
    [{ path: '/', element: <Shell />, children: [{ path: '*', element: <h1>Screen</h1> }] }],
    { initialEntries: [at] },
  );
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
  return screen.getByRole('navigation', { name: 'Main' });
}

describe('your session categories in the navigation (FR-TRN-46)', () => {
  it('lists each between Log and Trends, with no Train, and marks the one shown', async () => {
    const nav = await renderShell(
      [item('kitecraft', 'Kitecraft'), item('driftcraft', 'Driftcraft'), item('lacecraft', 'Lacecraft')],
      '/train?category=driftcraft',
    );

    const drift = await within(nav).findByRole('link', { name: 'Driftcraft' });
    expect(drift).toHaveAttribute('href', '/train?category=driftcraft');
    expect(drift).toHaveAttribute('aria-current', 'page');
    expect(within(nav).getByRole('link', { name: 'Kitecraft' })).not.toHaveAttribute('aria-current');
    expect(within(nav).queryByRole('link', { name: 'Train' })).toBeNull();
    const names = within(nav)
      .getAllByRole('listitem')
      .map((li) => li.textContent);
    expect(names.slice(0, 7)).toEqual([
      'Today',
      'Log',
      'Kitecraft',
      'Driftcraft',
      'Lacecraft',
      'More',
      'Trends',
    ]);
  });

  it('has no category item, and no More, with nothing in the menu', async () => {
    const nav = await renderShell([], '/');

    await within(nav).findByRole('link', { name: 'Trends' });
    expect(within(nav).queryByRole('button', { name: 'More' })).toBeNull();
    expect(within(nav).queryByRole('link', { name: 'Train' })).toBeNull();
  });

  it('keeps the phone rule for a narrow navigation: up to two, else the first and More', () => {
    expect(splitMenu(['a', 'b'])).toEqual({ shown: ['a', 'b'], more: [] });
    expect(splitMenu(['a', 'b', 'c'])).toEqual({ shown: ['a'], more: ['b', 'c'] });
    expect(splitMenu([])).toEqual({ shown: [], more: [] });
  });

  it('shows blocks only where a type records weight and reps', () => {
    const category = (records: string[]) =>
      ({ types: [{ id: 't', archived: false, setRecords: records }] }) as SessionCategoryView;
    expect(usesBlocks(category(['WEIGHT', 'REPS']))).toBe(true);
    expect(usesBlocks(category(['TIME']))).toBe(false);
    expect(usesBlocks(undefined)).toBe(true);
  });
});
