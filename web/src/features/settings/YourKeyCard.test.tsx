import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { afterEach, describe, expect, it } from 'vitest';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import { YourKeyCard } from './YourKeyCard';

// Your key on the web (SPEC §4.23): shown once Private is offered, the copies, approving a device
// and a new recovery code. Made-up ids and codes.
const copies = [
  { id: 'c1', kind: 'DEVICE', label: 'Android phone', createdAt: '2026-12-01T00:00:00Z' },
  { id: 'c2', kind: 'RECOVERY', createdAt: '2026-12-01T00:00:00Z' },
];

let server: FakeApi;

afterEach(() => server.restore());

async function open(status: object, routes: Record<string, Handler> = {}) {
  server = await signedInApi({ 'GET /api/v1/me/key': () => status, ...routes });
  render(
    <QueryClientProvider client={testClient()}>
      <YourKeyCard />
    </QueryClientProvider>,
  );
  return userEvent.setup();
}

describe('Your key', () => {
  it('stays hidden until Private is offered', async () => {
    await open({ custody: 'STANDARD', privateOffered: false, copies: [] });

    await expect.poll(() => server.to('GET /api/v1/me/key')).toHaveLength(1);
    expect(screen.queryByRole('heading', { name: 'Your key' })).not.toBeInTheDocument();
  });

  it('in Standard, says so and sends going Private to the phone', async () => {
    await open({
      custody: 'STANDARD',
      privateOffered: true,
      copies: [{ id: 'k1', kind: 'KMS', createdAt: '2026-12-01T00:00:00Z' }],
    });

    expect(await screen.findByText('Relentless’s copy')).toBeInTheDocument();
    expect(screen.getByText(/If you lose access, we can restore it/)).toBeInTheDocument();
    expect(screen.getByText(/To go Private/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Remove Relentless’s copy' })).not.toBeInTheDocument();
  });

  it('approves a device by its code', async () => {
    const user = await open(
      { custody: 'PRIVATE', privateOffered: true, copies },
      { 'POST /api/v1/me/key/approvals/approve': () => json(204) },
    );

    await user.type(await screen.findByRole('textbox', { name: 'Code' }), '48a2913');
    await user.click(screen.getByRole('button', { name: 'Approve' }));

    await expect.poll(() => server.to('POST /api/v1/me/key/approvals/approve')).toHaveLength(1);
    expect(server.to('POST /api/v1/me/key/approvals/approve')[0]!.body).toEqual({ code: '482913' });
    expect(await screen.findByRole('status')).toHaveTextContent('Approved');
  });

  it('says when no device is waiting with the code', async () => {
    const user = await open(
      { custody: 'PRIVATE', privateOffered: true, copies },
      { 'POST /api/v1/me/key/approvals/approve': () => json(404, { title: 'Not found' }) },
    );

    await user.type(await screen.findByRole('textbox', { name: 'Code' }), '111111');
    await user.click(screen.getByRole('button', { name: 'Approve' }));

    expect(await screen.findByRole('status')).toHaveTextContent('No device is waiting');
  });

  it('removes a copy after asking, and says why the last one can’t go', async () => {
    const user = await open(
      { custody: 'PRIVATE', privateOffered: true, copies },
      { 'DELETE /api/v1/me/key/copies/:id': () => json(409, { title: 'Last copy' }) },
    );

    await user.click(await screen.findByRole('button', { name: 'Remove Android phone' }));
    const confirm = screen.getByRole('group', { name: 'Remove Android phone' });
    await user.click(within(confirm).getByRole('button', { name: 'Remove' }));

    await expect.poll(() => server.to('DELETE /api/v1/me/key/copies/c1')).toHaveLength(1);
    expect(await screen.findByText(/would leave no way to unlock your data/)).toBeInTheDocument();
  });

  it('shows a new recovery code once', async () => {
    const user = await open(
      { custody: 'PRIVATE', privateOffered: true, copies },
      { 'POST /api/v1/me/key/recovery-code': () => ({ code: 'ABCD-EFGH-2345-6789' }) },
    );

    await user.click(await screen.findByRole('button', { name: 'New recovery code' }));
    await user.click(screen.getByRole('button', { name: 'Make one' }));

    expect(await screen.findByText('ABCD-EFGH-2345-6789')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'I’ve saved it' }));
    expect(screen.queryByText('ABCD-EFGH-2345-6789')).not.toBeInTheDocument();
  });
});
