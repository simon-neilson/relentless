import { act, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { createMemoryRouter, Link, RouterProvider } from 'react-router';
import { describe, expect, it } from 'vitest';
import { useLeaveGuard } from './useLeaveGuard';

function Editor() {
  const [text, setText] = useState('');
  const leave = useLeaveGuard(text !== '');
  return (
    <>
      {leave.prompt}
      <input aria-label="Text" value={text} onChange={(e) => setText(e.target.value)} />
      <Link to="/elsewhere">Elsewhere</Link>
    </>
  );
}

function setup() {
  const router = createMemoryRouter(
    [
      { path: '/', element: <Editor /> },
      { path: '/elsewhere', element: <p>Somewhere else</p> },
    ],
    { initialEntries: ['/'] },
  );
  render(<RouterProvider router={router} />);
  return router;
}

describe('leaving unsaved edits', () => {
  it('moves on without asking when nothing has changed', async () => {
    const router = setup();
    await act(async () => fireEvent.click(screen.getByText('Elsewhere')));
    expect(router.state.location.pathname).toBe('/elsewhere');
  });

  it('asks first, and staying keeps the edits', async () => {
    const router = setup();
    fireEvent.change(screen.getByLabelText('Text'), { target: { value: 'draft' } });
    await act(async () => fireEvent.click(screen.getByText('Elsewhere')));

    expect(screen.getByText('Leave without saving?')).toBeInTheDocument();
    await act(async () => fireEvent.click(screen.getByText('Keep editing')));

    expect(router.state.location.pathname).toBe('/');
    expect(screen.getByLabelText('Text')).toHaveValue('draft');
    expect(screen.queryByText('Leave without saving?')).not.toBeInTheDocument();
  });

  it('leaves when told to', async () => {
    const router = setup();
    fireEvent.change(screen.getByLabelText('Text'), { target: { value: 'draft' } });
    await act(async () => fireEvent.click(screen.getByText('Elsewhere')));
    await act(async () => fireEvent.click(screen.getByText('Leave')));

    expect(router.state.location.pathname).toBe('/elsewhere');
  });
});
