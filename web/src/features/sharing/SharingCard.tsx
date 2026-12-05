import { useEffect, useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router';
import { UserRound } from 'lucide-react';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { GlassCard } from '../../ui/GlassCard';
import { formatClock, formatDay } from '../../lib/dates';
import {
  lookedWords,
  sharingProblem,
  useChangeShare,
  useLooks,
  usePreviewCode,
  useShare,
  useSharing,
  useStopSharing,
  type ShareEntry,
  type SharePreview,
} from './data';
import settings from '../settings/Settings.module.css';
import styles from './Sharing.module.css';

/** What a manager never sees, in the person's words (FR-SHR-03). */
export const NEVER_SHARED =
  'They can see these, not change them. They never see your food, sleep, heart, body photos, money or ' +
  'chats with your coach. You can stop at any time, and you’ll see when they last looked.';

/**
 * Sharing (SPEC FR-SHR-04), under Data and privacy: everyone who can see part of your record, what
 * they see and when they last looked; change it, stop it, see their looks, or add a code. Hidden
 * while sharing is switched off.
 */
export function SharingCard() {
  const sharing = useSharing();
  const [params, setParams] = useSearchParams();
  const linked = params.get('shareCode');
  const [adding, setAdding] = useState(linked != null);
  if (!sharing.data) return null;
  const { shares, available, unavailableReason, maxManagers } = sharing.data;
  const room = shares.length < maxManagers;
  const done = () => {
    setAdding(false);
    if (linked) {
      params.delete('shareCode');
      setParams(params, { replace: true });
    }
  };

  return (
    <GlassCard className={settings.card} aria-labelledby="sharing-title" id="sharing">
      <header className={settings.cardHead}>
        <div className={settings.grow}>
          <h2 id="sharing-title" className={settings.cardTitle}>
            Sharing
          </h2>
          <p className="muted">
            People such as a trainer can see the parts of your record you choose, read-only. You see when they
            last looked, and you can change or stop it at any time.
          </p>
        </div>
      </header>
      {!available && <p className="muted">{unavailableReason}</p>}
      {shares.length > 0 && (
        <ul className={settings.rows}>
          {shares.map((share) => (
            <ShareRow key={share.id} share={share} />
          ))}
        </ul>
      )}
      {available &&
        (adding ? (
          <AddCode initial={linked ?? ''} onDone={done} />
        ) : room ? (
          <div className={settings.formActions}>
            <Button onClick={() => setAdding(true)}>Add a code</Button>
          </div>
        ) : (
          <p className="caption muted">You share with as many people as you can at once ({maxManagers}).</p>
        ))}
    </GlassCard>
  );
}

function whatTheySee(share: ShareEntry): string {
  const parts = share.categories.map((c) => c.name);
  if (share.body) parts.push('Body measurements');
  return parts.length ? parts.join(', ') : 'Nothing';
}

function ShareRow({ share }: { share: ShareEntry }) {
  const [mode, setMode] = useState<'view' | 'change' | 'looks' | 'stop'>('view');
  const stop = useStopSharing();
  const since = formatDay(new Date(share.since));
  return (
    <li className={styles.share}>
      <div className={settings.row}>
        <UserRound className={settings.deviceIcon} aria-hidden />
        <div className={settings.rowText}>
          <span className={settings.rowLabel}>
            {share.manager.displayName}
            {share.manager.title && <span className="muted"> · {share.manager.title}</span>}
          </span>
          <span className="caption">Sees {whatTheySee(share)}</span>
          <span className="caption muted">
            Since {since} · {lookedWords(share.lastViewedAt)}
          </span>
          {stop.isError && <span className={settings.problem}>{sharingProblem(stop.error)}</span>}
        </div>
        <div className={settings.control}>
          <Button variant="ghost" onClick={() => setMode(mode === 'change' ? 'view' : 'change')}>
            Change what they see
          </Button>
          <Button variant="ghost" onClick={() => setMode(mode === 'looks' ? 'view' : 'looks')}>
            Their looks
          </Button>
          <Button variant="ghost" onClick={() => setMode('stop')}>
            Stop sharing
          </Button>
        </div>
      </div>
      {mode === 'change' && <ChangeShare share={share} onDone={() => setMode('view')} />}
      {mode === 'looks' && <Looks id={share.id} />}
      {mode === 'stop' && (
        <ConfirmDialog
          title={`Stop sharing with ${share.manager.displayName}?`}
          confirm="Stop sharing"
          cancel="Keep sharing"
          onCancel={() => setMode('view')}
          onConfirm={() => {
            stop.mutate(share.id);
            setMode('view');
          }}
        >
          They lose access at once. Nothing of yours changes, and they keep nothing of it.
        </ConfirmDialog>
      )}
    </li>
  );
}

interface Choice {
  id: string;
  name: string;
  asked?: boolean;
}

/** One switch per area (FR-SHR-03): each category, and body measurements. */
function Choices({
  choices,
  chosen,
  body,
  onToggle,
  onBody,
}: {
  choices: Choice[];
  chosen: Set<string>;
  body: boolean;
  onToggle: (id: string) => void;
  onBody: (on: boolean) => void;
}) {
  return (
    <fieldset className={styles.choices}>
      <legend className="label">What they see</legend>
      {choices.map((c) => (
        <label key={c.id} className={styles.choice}>
          <input type="checkbox" checked={chosen.has(c.id)} onChange={() => onToggle(c.id)} />
          <span>{c.name}</span>
        </label>
      ))}
      <label className={styles.choice}>
        <input type="checkbox" checked={body} onChange={(e) => onBody(e.target.checked)} />
        <span>Body measurements</span>
        <span className="caption muted">Weight trend and tape measurements</span>
      </label>
    </fieldset>
  );
}

function toggle(set: Set<string>, id: string): Set<string> {
  const next = new Set(set);
  if (!next.delete(id)) next.add(id);
  return next;
}

function ChangeShare({ share, onDone }: { share: ShareEntry; onDone: () => void }) {
  const sharing = useSharing();
  const change = useChangeShare();
  const [chosen, setChosen] = useState(() => new Set(share.categories.map((c) => c.id)));
  const [body, setBody] = useState(share.body);
  const choices = sharing.data?.categories ?? [];
  const nothing = chosen.size === 0 && !body;
  return (
    <form
      className={styles.panel}
      onSubmit={(e: FormEvent) => {
        e.preventDefault();
        change.mutate({ id: share.id, categoryIds: [...chosen], body }, { onSuccess: onDone });
      }}
    >
      <Choices
        choices={choices}
        chosen={chosen}
        body={body}
        onToggle={(id) => setChosen(toggle(chosen, id))}
        onBody={setBody}
      />
      {nothing && <p className="caption muted">To share nothing, stop sharing instead.</p>}
      {change.isError && <p className={settings.problem}>{sharingProblem(change.error)}</p>}
      <div className={settings.formActions}>
        <Button type="button" variant="ghost" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" variant="primary" disabled={nothing || change.isPending}>
          Save
        </Button>
      </div>
    </form>
  );
}

function Looks({ id }: { id: string }) {
  const looks = useLooks(id);
  if (looks.isPending) return <p className="caption muted">Loading their looks…</p>;
  const list = looks.data ?? [];
  if (!list.length) return <p className="caption muted">They haven’t looked in the last 90 days.</p>;
  return (
    <table className={`${styles.table} ${styles.looks}`}>
      <caption className="caption muted">Their looks over the last 90 days</caption>
      <thead>
        <tr>
          <th scope="col">Day</th>
          <th scope="col">Time</th>
          <th scope="col">Page</th>
        </tr>
      </thead>
      <tbody>
        {list.map((look) => (
          <tr key={look.at + look.page}>
            <td>{formatDay(new Date(look.at))}</td>
            <td>{formatClock(look.at)}</td>
            <td>{pageName(look.page)}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

const PAGES: Record<string, string> = {
  overview: 'Overview',
  sessions: 'Sessions',
  session: 'A session',
  exercises: 'Exercises',
  exercise: 'An exercise',
  plan: 'Plan',
  body: 'Body',
};

export function pageName(page: string): string {
  return PAGES[page] ?? page;
}

/** Add a code (FR-SHR-02, FR-SHR-03): enter it, see who's asking and for what, then share or not. */
function AddCode({ initial, onDone }: { initial: string; onDone: () => void }) {
  const [code, setCode] = useState(initial);
  const preview = usePreviewCode();
  const { mutate } = preview;
  useEffect(() => {
    if (initial) mutate(initial);
  }, [initial, mutate]);
  if (preview.data) return <Ask code={code} preview={preview.data} onDone={onDone} />;
  return (
    <form
      className={styles.panel}
      onSubmit={(e: FormEvent) => {
        e.preventDefault();
        preview.mutate(code.trim());
      }}
    >
      <label className={settings.field}>
        <span className="label">Their code</span>
        <input
          className={settings.input}
          value={code}
          onChange={(e) => setCode(e.target.value.toUpperCase())}
          placeholder="7KQ2-M9XD-4TPA"
          autoComplete="off"
          spellCheck={false}
          maxLength={20}
          aria-invalid={preview.isError}
        />
      </label>
      {preview.isError && <p className={settings.problem}>{sharingProblem(preview.error)}</p>}
      <div className={settings.formActions}>
        <Button type="button" variant="ghost" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" variant="primary" disabled={!code.trim() || preview.isPending}>
          Next
        </Button>
      </div>
    </form>
  );
}

function Ask({ code, preview, onDone }: { code: string; preview: SharePreview; onDone: () => void }) {
  const share = useShare();
  const [chosen, setChosen] = useState(
    () => new Set(preview.categories.filter((c) => c.asked).map((c) => c.id)),
  );
  const [body, setBody] = useState(preview.bodyAsked);
  const nothing = chosen.size === 0 && !body;
  if (preview.existingShareId) {
    return (
      <div className={styles.panel}>
        <p>You already share with {preview.manager.displayName}. Change what they see above.</p>
        <div className={settings.formActions}>
          <Button onClick={onDone}>Done</Button>
        </div>
      </div>
    );
  }
  return (
    <form
      className={styles.panel}
      onSubmit={(e: FormEvent) => {
        e.preventDefault();
        share.mutate({ code, categoryIds: [...chosen], body }, { onSuccess: onDone });
      }}
    >
      <p className={settings.rowLabel}>
        {preview.manager.displayName}
        {preview.manager.title && <span className="muted"> · {preview.manager.title}</span>} would like to see
        your progress.
      </p>
      <Choices
        choices={preview.categories}
        chosen={chosen}
        body={body}
        onToggle={(id) => setChosen(toggle(chosen, id))}
        onBody={setBody}
      />
      {preview.askedNotRecorded.length > 0 && (
        <p className="caption muted">
          They also asked for {preview.askedNotRecorded.join(', ')}, which you don’t record yet. You can turn
          it on later.
        </p>
      )}
      <p className="caption muted">{NEVER_SHARED}</p>
      {share.isError && <p className={settings.problem}>{sharingProblem(share.error)}</p>}
      <div className={settings.formActions}>
        <Button type="button" variant="ghost" onClick={onDone}>
          Not now
        </Button>
        <Button type="submit" variant="primary" disabled={nothing || share.isPending}>
          Share
        </Button>
      </div>
    </form>
  );
}
