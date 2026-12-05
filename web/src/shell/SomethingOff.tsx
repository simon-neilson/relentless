import { useEffect, useId, useRef, useState } from 'react';
import { api } from '../api/client';
import { flushProblems } from '../problems/reporter';
import { routeText } from '../problems/problemText';
import { Button } from '../ui/Button';
import styles from '../ui/ConfirmDialog.module.css';
import own from './SomethingOff.module.css';

/**
 * Something's off? (SPEC FR-ADM-16): what happened, in the person's words if they want, sent to the
 * owner with the screen and build. The problems the page met just before go first, so the owner
 * sees them with the note.
 *
 * A picture of the screen they were on goes too, if they keep it: the dialog shows it, opens it
 * full size and lets them take it out. It's held only in memory (FR-WEB-11).
 */
export function SomethingOffDialog({
  screenshot,
  initialWords = '',
  onClose,
}: {
  /** The picture being taken as the dialog opened; null for none. */
  screenshot?: Promise<Blob | null> | null;
  /** Words to start the note with, such as what a settings search looked for (FR-SET-08). */
  initialWords?: string;
  onClose: (sent: boolean) => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const [words, setWords] = useState(initialWords);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [screen] = useState(() => routeText(window.location.pathname));
  const picture = usePicture(screenshot ?? null);
  const [keep, setKeep] = useState(true);
  const [full, setFull] = useState(false);
  const attached = keep && picture.blob ? picture.blob : null;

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
      const result = attached
        ? await api.POST('/api/v1/me/something-off/with-screenshot', {
            body: noteForm(attached, screen, words.trim()) as unknown as { screenshot: string },
            bodySerializer: (body) => body as unknown as FormData,
          })
        : await api.POST('/api/v1/me/something-off', {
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
        if (full) setFull(false);
        else onClose(false);
      }}
    >
      <h2 id={`${id}-title`} className={styles.title}>
        Something’s off?
      </h2>
      <div className={styles.body}>
        <p>
          {screenshot && keep
            ? 'Say what happened, if you like. The screen you were on and anything that went wrong in the last few minutes go with it.'
            : 'Say what happened, if you like. The screen you were on and anything that went wrong in the last few minutes go with it, never your health data.'}
        </p>
        {screenshot &&
          (keep ? (
            <div className={own.picture}>
              {picture.url ? (
                <button
                  type="button"
                  className={own.thumb}
                  onClick={() => setFull(true)}
                  aria-label="The screenshot that goes with it. Opens it full size."
                >
                  <img src={picture.url} alt="" />
                </button>
              ) : (
                <span className={own.waiting} aria-live="polite">
                  {picture.done ? 'No picture this time.' : 'Taking a picture of the screen…'}
                </span>
              )}
              <div className={own.about}>
                <p className="label">
                  A picture of the screen you were on goes too. It may show your health data: only the owner
                  sees it, and it’s deleted after 30 days.
                </p>
                <Button variant="ghost" onClick={() => setKeep(false)}>
                  Take it out
                </Button>
              </div>
            </div>
          ) : (
            <div className={own.removed}>
              <span className="label">No picture goes with it.</span>
              <Button variant="ghost" onClick={() => setKeep(true)}>
                Put it back
              </Button>
            </div>
          ))}
        {full && picture.url && (
          <div className={own.full}>
            <img src={picture.url} alt="The screenshot that goes with it, full size" />
            <Button variant="ghost" onClick={() => setFull(false)}>
              Close the picture
            </Button>
          </div>
        )}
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
        <Button onClick={() => void send()} disabled={sending || (!!screenshot && keep && !picture.done)}>
          {sending ? 'Sending…' : 'Send'}
        </Button>
      </div>
    </dialog>
  );
}

/** How long "Sent" shows in place of Something's off? before the button comes back for the next note. */
export const SENT_THANKS_MS = 4000;

/**
 * Whether to show the thanks for a note just sent. It goes back to false on its own after a few
 * seconds, so the button reads Something's off? again and it's clear another note can be sent.
 */
export function useSentThanks(ms = SENT_THANKS_MS) {
  const [thanks, setThanks] = useState(false);
  useEffect(() => {
    if (!thanks) return;
    const timer = setTimeout(() => setThanks(false), ms);
    return () => clearTimeout(timer);
  }, [thanks, ms]);
  return [thanks, setThanks] as const;
}

function noteForm(picture: Blob, screen: string, words: string): FormData {
  const form = new FormData();
  form.append('screenshot', picture, picture.type === 'image/png' ? 'screen.png' : 'screen.jpg');
  form.append('build', __APP_VERSION__);
  form.append('screen', screen);
  form.append('words', words);
  return form;
}

/** The picture once it's ready, with a blob URL to show it that's revoked when it's gone. */
function usePicture(pending: Promise<Blob | null> | null) {
  const [state, setState] = useState<{ blob: Blob | null; url: string | null; done: boolean }>({
    blob: null,
    url: null,
    done: pending == null,
  });
  useEffect(() => {
    if (!pending) return;
    let url: string | null = null;
    let live = true;
    void pending.then((blob) => {
      if (!live) return;
      url = blob ? URL.createObjectURL(blob) : null;
      setState({ blob, url, done: true });
    });
    return () => {
      live = false;
      if (url) URL.revokeObjectURL(url);
    };
  }, [pending]);
  return state;
}
