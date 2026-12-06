import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fakeApi, type FakeApi } from '../test/fakeApi';
import { SignInPage } from './SignInPage';

let server: FakeApi | undefined;

afterEach(() => {
  server?.restore();
  server = undefined;
  sessionStorage.clear();
});

const NONE = { google: false, apple: false, appleInBrowser: false, microsoft: false };

describe('sign-in', () => {
  it('offers the shared-computer choice and points newcomers to the app', () => {
    server = fakeApi({ 'GET /api/v1/auth/providers': () => NONE });
    render(<SignInPage reason={undefined} />);

    expect(screen.getByRole('heading', { name: 'Your coach, at your desk' })).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: /shared computer/i })).not.toBeChecked();
    expect(screen.getByText(/Set it up in the app first/)).toBeInTheDocument();
  });

  it('says why after the idle lock', () => {
    server = fakeApi({ 'GET /api/v1/auth/providers': () => NONE });
    render(<SignInPage reason="locked" />);

    expect(screen.getByRole('heading', { name: 'Locked after 30 minutes away' })).toBeInTheDocument();
    // The lock shows only the wordmark and the sign-in buttons (FR-WEB-03).
    expect(screen.queryByText('Make your data mean something.')).not.toBeInTheDocument();
  });

  it('says what Relentless is beside sign-in (D81)', () => {
    server = fakeApi({ 'GET /api/v1/auth/providers': () => NONE });
    render(<SignInPage reason={undefined} />);

    expect(screen.getByRole('heading', { name: 'Make your data mean something.' })).toBeInTheDocument();
    expect(screen.getByText('Goals at the centre')).toBeInTheDocument();
  });

  it('says so when nothing is set up, rather than showing a broken button', async () => {
    server = fakeApi({ 'GET /api/v1/auth/providers': () => NONE });
    render(<SignInPage reason={undefined} />);

    expect(await screen.findByRole('alert')).toHaveTextContent("Sign-in isn't set up for this build.");
    expect(screen.queryByRole('button', { name: /Microsoft|Apple/ })).not.toBeInTheDocument();
  });

  it('offers Microsoft and Apple once the server has them, and leaves for the provider', async () => {
    server = fakeApi({
      'GET /api/v1/auth/providers': () => ({ ...NONE, microsoft: true, appleInBrowser: true }),
    });
    const assign = vi.fn();
    vi.stubGlobal('location', { ...window.location, assign, pathname: '/trends', search: '' });
    render(<SignInPage reason={undefined} />);

    expect(await screen.findByRole('button', { name: 'Continue with Apple' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Continue with Microsoft' }));

    // The challenge is hashed with Web Crypto, which resolves outside React's act, so wait for the
    // redirect rather than expect it the moment the click returns.
    await waitFor(() =>
      expect(assign).toHaveBeenCalledWith(
        expect.stringMatching(/^\/api\/v1\/auth\/browser\/microsoft\/start\?client=web&challenge=[\w-]{43}$/),
      ),
    );
    expect(JSON.parse(sessionStorage.getItem('relentless-browser-sign-in')!)).toMatchObject({
      returnTo: '/trends',
      sharedComputer: false,
    });
  });
});
