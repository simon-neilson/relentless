import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { afterEach, describe, expect, it } from 'vitest';
import type { Entry } from '../../api/types';
import { json, signedInApi, testClient, type FakeApi } from '../../test/fakeApi';
import { EntryDetails } from './EntryDetails';

// Saving a logged food to your foods from its details (FR-FOOD-05). Made-up figures.
const entry = {
  id: 'e1',
  kind: 'FOOD',
  occurredOn: '2026-11-19',
  description: '80 g test crisps',
  provenance: 'ESTIMATED',
  food: { quantity: 80, unit: 'g', kcal: 400, mealSlot: 'SNACK' },
} as Entry;

let server: FakeApi;
afterEach(() => server.restore());

describe('an entry’s details', () => {
  it('saves a logged food to your foods and says how it was saved', async () => {
    server = await signedInApi({
      'POST /api/v1/library/foods/from-entry/:id': () =>
        json(200, {
          food: { id: 'f1', name: 'test crisps', basis: 'PER_100G', kcal: 500 },
          created: true,
          linked: 3,
        }),
    });
    render(
      <QueryClientProvider client={testClient()}>
        <EntryDetails entry={entry} />
      </QueryClientProvider>,
    );
    await userEvent.setup().click(screen.getByRole('button', { name: 'Save to my foods' }));
    await waitFor(() => expect(server.to('POST /api/v1/library/foods/from-entry/e1')).toHaveLength(1));
    expect(
      await screen.findByText('Saved to your foods as test crisps, per 100 g. 3 entries of it are linked.'),
    ).toBeInTheDocument();
  });

  it('says a food already linked is in your foods', async () => {
    server = await signedInApi({});
    render(
      <QueryClientProvider client={testClient()}>
        <EntryDetails entry={{ ...entry, food: { ...entry.food, foodItemId: 'f1' } } as Entry} />
      </QueryClientProvider>,
    );
    expect(screen.getByText('In your foods.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save to my foods' })).not.toBeInTheDocument();
  });
});
