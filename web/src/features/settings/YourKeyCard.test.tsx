import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { afterEach, describe, expect, it } from 'vitest';
import { toBase64Url } from '../../auth/approval';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import { stubPasskeys, type FakePasskeys } from '../../test/passkeys';
import { YourKeyCard } from './YourKeyCard';

// Your key on the web (SPEC §4.23): shown once Private is offered, the copies, approving a device
// and a new recovery code. Made-up ids and codes.
const copies = [
  { id: 'c1', kind: 'DEVICE', label: 'Android phone', createdAt: '2026-12-01T00:00:00Z' },
  { id: 'c2', kind: 'RECOVERY', createdAt: '2026-12-01T00:00:00Z' },
];

let server: FakeApi;
let passkeys: FakePasskeys | undefined;

afterEach(() => {
  server.restore();
  passkeys?.restore();
  passkeys = undefined;
});

const ME = { id: '00000000-0000-4000-8000-0000000000a1', email: 'someone@example.com' };

async function open(status: object, routes: Record<string, Handler> = {}) {
  server = await signedInApi({ 'GET /api/v1/me/key': () => status, 'GET /api/v1/me': () => ME, ...routes });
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

  describe('a passkey', () => {
    const rawId = new TextEncoder().encode('made-up-credential');
    const secret = new Uint8Array(32).fill(3);

    it('is made and added as a copy, asked again when the browser gives no secret at once', async () => {
      passkeys = stubPasskeys({ rawId, prf: secret, enabled: true });
      const user = await open(
        { custody: 'PRIVATE', privateOffered: true, copies },
        { 'POST /api/v1/me/key/copies': () => json(201, { id: 'c9', kind: 'PASSKEY' }) },
      );

      await user.click(await screen.findByRole('button', { name: 'Add a passkey' }));

      expect(await screen.findByRole('status')).toHaveTextContent('Added');
      const made = passkeys.created[0]!.publicKey!;
      expect(made.rp.id).toBe(location.hostname);
      expect(made.user.name).toBe(ME.email);
      expect(passkeys.asked).toHaveLength(1);
      expect(server.to('POST /api/v1/me/key/copies')[0]!.body).toEqual({
        kind: 'PASSKEY',
        label: 'Passkey',
        secret: toBase64Url(secret),
        credentialId: toBase64Url(rawId),
      });
    });

    it('says when the passkey can’t hold a copy, and adds nothing', async () => {
      passkeys = stubPasskeys({ rawId, enabled: false });
      const user = await open({ custody: 'PRIVATE', privateOffered: true, copies });

      await user.click(await screen.findByRole('button', { name: 'Add a passkey' }));

      expect(await screen.findByRole('status')).toHaveTextContent('can’t hold a copy of your key');
      expect(server.to('POST /api/v1/me/key/copies')).toHaveLength(0);
    });

    it('isn’t offered where the browser has no passkeys', async () => {
      await open({ custody: 'PRIVATE', privateOffered: true, copies });

      expect(await screen.findByText('Recovery code')).toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Add a passkey' })).not.toBeInTheDocument();
    });
  });
});
