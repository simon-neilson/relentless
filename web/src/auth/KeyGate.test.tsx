import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider, useQuery } from '@tanstack/react-query';
import { afterEach, describe, expect, it } from 'vitest';
import { api, data } from '../api/client';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../test/fakeApi';
import { stubPasskeys, type FakePasskeys } from '../test/passkeys';
import { sealCopy } from '../test/sealCopy';
import { toBase64Url } from './approval';
import { KEY_HEADER, pageKey, resetKeyForTests } from './key';
import { KeyGate } from './KeyGate';
import { session } from './session';

// A Private account on the web (FR-KEY-04, FR-KEY-06): a 423 covers the page, it's approved from
// another device, and the key it gets lives in memory and goes with every call. Made-up ids.
const COPY = '00000000-0000-4000-8000-0000000000d1.c2VjcmV0LWZvci10aGlzLXBhZ2U';

let server: FakeApi;
let passkeys: FakePasskeys | undefined;

afterEach(() => {
  server.restore();
  passkeys?.restore();
  passkeys = undefined;
  resetKeyForTests();
});

function Settings() {
  const settings = useQuery({
    queryKey: ['settings'],
    queryFn: async () => data(await api.GET('/api/v1/settings')),
  });
  return <p>{settings.isSuccess ? 'Your settings' : 'Not loaded'}</p>;
}

async function open(approved: () => string | undefined, routes: Record<string, Handler> = {}) {
  let publicKey = '';
  server = await signedInApi({
    'GET /api/v1/settings': (call) =>
      call.headers.get(KEY_HEADER) === COPY ? { settings: [] } : json(423, { title: 'Locked' }),
    'POST /api/v1/me/key/approvals': (call) => {
      publicKey = (call.body as { publicKey: string }).publicKey;
      return json(201, { id: 'a1', code: '482913', expiresAt: '2030-01-01T00:00:00Z' });
    },
    'GET /api/v1/me/key/approvals/a1': async () => {
      const status = approved();
      if (status === 'EXPIRED') return { status, sealedCopy: null };
      if (status !== 'APPROVED') return { status: 'WAITING', sealedCopy: null };
      return { status, sealedCopy: await sealCopy(publicKey, COPY) };
    },
    ...routes,
  });
  render(
    <QueryClientProvider client={testClient()}>
      <KeyGate pollMs={20}>
        <Settings />
      </KeyGate>
    </QueryClientProvider>,
  );
  return userEvent.setup();
}

describe('a Private account on the web', () => {
  it('is locked by a 423, approved from another device, then loads with the key', async () => {
    let status = 'WAITING';
    const user = await open(() => status);

    expect(await screen.findByRole('heading', { name: 'Unlock your data' })).toBeInTheDocument();
    expect(screen.queryByText(/recovery code/i)).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Approve from another device' }));
    expect(await screen.findByText('482913')).toBeInTheDocument();
    const asked = server.to('POST /api/v1/me/key/approvals')[0]!.body as { label: string; publicKey: string };
    expect(asked.label).toBe('Web browser');

    status = 'APPROVED';

    expect(await screen.findByText('Your settings')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Unlock your data' })).not.toBeInTheDocument();
    expect(server.to('GET /api/v1/settings').at(-1)!.headers.get(KEY_HEADER)).toBe(COPY);
  });

  it('says when the code expired and offers a new one', async () => {
    const user = await open(() => 'EXPIRED');

    await user.click(await screen.findByRole('button', { name: 'Approve from another device' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('That code expired');
    expect(screen.getByRole('button', { name: 'Get a new code' })).toBeInTheDocument();
  });

  it('opens with a passkey first, when the account has one', async () => {
    const rawId = new TextEncoder().encode('made-up-credential');
    const secret = new Uint8Array(32).fill(7);
    passkeys = stubPasskeys({ rawId, prf: secret });
    const user = await open(() => 'WAITING', {
      'GET /api/v1/me/key': () => ({
        custody: 'PRIVATE',
        privateOffered: true,
        copies: [
          { id: 'c9', kind: 'PASSKEY', label: 'Passkey', credentialId: toBase64Url(rawId), createdAt: null },
          { id: 'c2', kind: 'RECOVERY', createdAt: null },
        ],
      }),
      'GET /api/v1/settings': (call) =>
        call.headers.get(KEY_HEADER) === `c9.${toBase64Url(secret)}`
          ? { settings: [] }
          : json(423, { title: 'Locked' }),
    });

    await user.click(await screen.findByRole('button', { name: 'Use your passkey' }));

    expect(await screen.findByText('Your settings')).toBeInTheDocument();
    const allowed = passkeys.asked[0]!.publicKey!.allowCredentials!;
    expect(allowed.map((c) => toBase64Url(new Uint8Array(c.id as ArrayBuffer)))).toEqual([
      toBase64Url(rawId),
    ]);
  });

  it('offers only approval when the account has no passkey', async () => {
    passkeys = stubPasskeys('cancelled');
    await open(() => 'WAITING', {
      'GET /api/v1/me/key': () => ({ custody: 'PRIVATE', privateOffered: true, copies: [] }),
    });

    expect(await screen.findByRole('button', { name: 'Approve from another device' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Use your passkey' })).not.toBeInTheDocument();
  });

  it('forgets the key when the session ends', async () => {
    server = await signedInApi({});
    pageKey.unlock(COPY);
    expect(pageKey.header()).toBe(COPY);

    await session.signOut();

    await waitFor(() => expect(pageKey.header()).toBeUndefined());
  });
});
