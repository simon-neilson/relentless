import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { SignInPage } from './SignInPage';

describe('sign-in', () => {
  it('offers the shared-computer choice and points newcomers to the app', () => {
    render(<SignInPage reason={undefined} />);

    expect(screen.getByRole('heading', { name: 'Your coach, at your desk' })).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: /shared computer/i })).not.toBeChecked();
    expect(screen.getByText(/Set it up in the app first/)).toBeInTheDocument();
  });

  it('says why after the idle lock', () => {
    render(<SignInPage reason="locked" />);

    expect(screen.getByRole('heading', { name: 'Locked after 30 minutes away' })).toBeInTheDocument();
  });

  it('says so when this build has no Google client ID, rather than showing a broken button', () => {
    render(<SignInPage reason={undefined} />);

    expect(screen.getByRole('alert')).toHaveTextContent("Google sign-in isn't set up for this build.");
  });
});
