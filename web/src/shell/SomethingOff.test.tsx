import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { json, signedInApi, type FakeApi } from '../test/fakeApi';
import { SomethingOffDialog } from './SomethingOff';

// Something's off? with a picture of the screen, which the person sees and can take out (FR-ADM-16).

let server: FakeApi | undefined;
const created = URL.createObjectURL;
const revoked = URL.revokeObjectURL;

beforeEach(() => {
  URL.createObjectURL = (() => 'blob:screenshot') as typeof URL.createObjectURL;
  URL.revokeObjectURL = vi.fn();
});

afterEach(() => {
  server?.restore();
  URL.createObjectURL = created;
  URL.revokeObjectURL = revoked;
});

async function open(picture: Blob | null) {
  server = await signedInApi({
    'POST /api/v1/me/problems': () => json(204),
    'POST /api/v1/me/something-off': () => json(204),
    'POST /api/v1/me/something-off/with-screenshot': () => json(204),
  });
  const onClose = vi.fn();
  render(<SomethingOffDialog screenshot={Promise.resolve(picture)} onClose={onClose} />);
  return onClose;
}

const picture = () => new Blob([new Uint8Array([0xff, 0xd8, 0xff])], { type: 'image/jpeg' });

describe('Something’s off with a screenshot', () => {
  it('shows the picture and sends it with the note', async () => {
    const onClose = await open(picture());

    expect(
      await screen.findByRole('button', { name: /opens it full size/i, hidden: true }),
    ).toBeInTheDocument();
    expect(screen.getByText(/only the owner sees it/)).toBeInTheDocument();

    // The dialog isn't open in jsdom, so type by changing the field directly.
    fireEvent.change(screen.getByLabelText('What happened? (optional)'), {
      target: { value: 'The chart is empty' },
    });
    await userEvent.click(screen.getByRole('button', { name: 'Send', hidden: true }));

    await waitFor(() => expect(onClose).toHaveBeenCalledWith(true));
    const sent = server!.to('POST /api/v1/me/something-off/with-screenshot');
    expect(sent).toHaveLength(1);
    expect(sent[0]!.headers.get('content-type')).toMatch(/^multipart\/form-data/);
    const body = String(sent[0]!.body);
    expect(body).toContain('name="screenshot"');
    expect(body).toContain('The chart is empty');
    expect(server!.to('POST /api/v1/me/something-off')).toHaveLength(0);
  });

  it('sends no picture once it’s taken out, and can put it back', async () => {
    const onClose = await open(picture());
    await userEvent.click(await screen.findByRole('button', { name: 'Take it out', hidden: true }));
    expect(screen.getByText('No picture goes with it.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /opens it full size/i, hidden: true })).toBeNull();

    await userEvent.click(screen.getByRole('button', { name: 'Put it back', hidden: true }));
    expect(screen.getByRole('button', { name: /opens it full size/i, hidden: true })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Take it out', hidden: true }));

    await userEvent.click(screen.getByRole('button', { name: 'Send', hidden: true }));
    await waitFor(() => expect(onClose).toHaveBeenCalledWith(true));
    expect(server!.to('POST /api/v1/me/something-off')).toHaveLength(1);
    expect(server!.to('POST /api/v1/me/something-off/with-screenshot')).toHaveLength(0);
  });

  it('still sends the note when no picture could be taken', async () => {
    const onClose = await open(null);
    expect(await screen.findByText('No picture this time.')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Send', hidden: true }));
    await waitFor(() => expect(onClose).toHaveBeenCalledWith(true));
    expect(server!.to('POST /api/v1/me/something-off')).toHaveLength(1);
  });
});
