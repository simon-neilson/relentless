import { useEffect, useId, useRef, useState } from 'react';
import { api } from '../api/client';
import { flushProblems } from '../problems/reporter';
import { routeText } from '../problems/problemText';
import { Button } from '../ui/Button';
import styles from '../ui/ConfirmDialog.module.css';

/**
 * Something's off? (SPEC FR-ADM-16): what happened, in the person's words if they want, sent to the
 * owner with the screen and build. The problems the page met just before go first, so the owner
 * sees them with the note.
 */
export function SomethingOffDialog({ onClose }: { onClose: (sent: boolean) => void }) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const [words, setWords] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [screen] = useState(() => routeText(window.location.pathname));

  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) dialog.showModal?.();
    return () => dialog?.close?.();
  }, []);

  async function send() {
    setSending(true);
    setError(null);
    try {
      await flushProblems();
      const result = await api.POST('/api/v1/me/something-off', {
        body: { build: __APP_VERSION__, screen, words: words.trim() },
      });
      if (!result.response.ok) throw new Error(`The server answered ${result.response.status}`);
      onClose(true);
    } catch {
      setSending(false);
      setError('It couldn’t be sent. Check your connection and try again.');
    }
  }

  return (
    <dialog
      ref={ref}
      className={styles.dialog}
      aria-labelledby={`${id}-title`}
      onCancel={(event) => {
        event.preventDefault();
        onClose(false);
      }}
    >
      <h2 id={`${id}-title`} className={styles.title}>
        Something’s off?
      </h2>
      <div className={styles.body}>
        <p>
          Say what happened, if you like. The screen you were on and anything that went wrong in the last few
          minutes go with it, never your health data.
        </p>
        <label className="label" htmlFor={`${id}-words`} style={{ display: 'block', marginTop: 12 }}>
          What happened? (optional)
        </label>
        <textarea
          id={`${id}-words`}
          value={words}
          maxLength={2000}
          rows={5}
          onChange={(event) => setWords(event.target.value)}
          style={{ width: '100%', marginTop: 6, font: 'inherit' }}
        />
        {error && (
          <p role="alert" style={{ marginTop: 8 }}>
            {error}
          </p>
        )}
      </div>
      <div className={styles.actions}>
        <Button variant="ghost" onClick={() => onClose(false)}>
          Cancel
        </Button>
        <Button onClick={() => void send()} disabled={sending}>
          {sending ? 'Sending…' : 'Send'}
        </Button>
      </div>
    </dialog>
  );
}
