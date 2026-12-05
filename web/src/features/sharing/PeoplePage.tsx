import { useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import { Copy } from 'lucide-react';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { formatDay, parseIsoDate } from '../../lib/dates';
import {
  codeLink,
  lastSessionWords,
  sharingProblem,
  sortPeople,
  useAcceptTerms,
  useAskOptions,
  useManager,
  useNewCode,
  usePeople,
  useRemovePerson,
  useSaveManager,
  useSetManagerOnly,
  weekWords,
  type ManagerProfile,
  type PeopleCode,
  type PeopleSort,
  type PersonSummary,
} from './data';
import settings from '../settings/Settings.module.css';
import styles from './Sharing.module.css';

const SORTS: { value: PeopleSort; label: string }[] = [
  { value: 'recent', label: 'Recent' },
  { value: 'longest', label: 'Longest since a session' },
  { value: 'name', label: 'A to Z' },
];

/**
 * People (SPEC FR-SHR-06), for a manager: everyone sharing with them, as a table to sort, and the
 * code to give people. Read-only: nothing here changes anyone's record.
 */
export default function PeoplePage() {
  const manager = useManager();
  if (manager.isPending) return <Page title="People">{null}</Page>;
  if (!manager.data) {
    return (
      <Page title="People">
        <p className="muted">People is for managers, such as personal trainers.</p>
      </Page>
    );
  }
  return (
    <Page title="People">
      <div className={styles.top}>
        <PeopleTable />
        <div className={styles.grid}>
          {manager.data.termsAccepted ? <CodeCard /> : <TermsCard profile={manager.data} />}
          <ProfileCard profile={manager.data} />
          {manager.data.managerOnly && <YourselfCard />}
        </div>
      </div>
    </Page>
  );
}

function PeopleTable() {
  const people = usePeople();
  const [sort, setSort] = useState<PeopleSort>('recent');
  const list = sortPeople(people.data?.people ?? [], sort);
  return (
    <GlassCard className={styles.card} aria-labelledby="people-title">
      <div className={styles.row}>
        <h2 id="people-title" className={styles.grow}>
          Sharing with you
        </h2>
        <Segmented label="Sort by" segments={SORTS} value={sort} onChange={setSort} size="small" />
      </div>
      {people.isError && <p className={settings.problem}>{sharingProblem(people.error)}</p>}
      {people.data && list.length === 0 && (
        <p className="muted">
          No one yet. Give people your code: they choose what you see, and can stop at any time.
        </p>
      )}
      {list.length > 0 && (
        <div className={styles.scroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">Name</th>
                <th scope="col">Shares</th>
                <th scope="col">Last session</th>
                <th scope="col" className={styles.number}>
                  This week
                </th>
                <th scope="col" className={styles.number}>
                  Records this week
                </th>
                <th scope="col">You looked</th>
                <th scope="col">
                  <span className="visually-hidden">Remove</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {list.map((person) => (
                <PersonRow key={person.shareId} person={person} />
              ))}
            </tbody>
          </table>
        </div>
      )}
      {people.data && (
        <p className="caption muted">
          {people.data.joined === 1
            ? '1 person has joined with your code.'
            : `${people.data.joined} people have joined with your code.`}
        </p>
      )}
    </GlassCard>
  );
}

function PersonRow({ person }: { person: PersonSummary }) {
  const remove = useRemovePerson();
  const [confirming, setConfirming] = useState(false);
  if (person.endedAt) {
    return (
      <tr className={styles.ended}>
        <td>
          <span className={styles.dotSpace} />
          {person.name}
        </td>
        <td colSpan={6}>No longer sharing</td>
      </tr>
    );
  }
  const last = person.lastSession;
  const lastDay = parseIsoDate(last?.day);
  return (
    <tr>
      <td>
        {person.newSinceLook ? (
          <span className={styles.dot} title="New since you looked" aria-label="New since you looked" />
        ) : (
          <span className={styles.dotSpace} />
        )}
        <Link className={styles.link} to={`/people/${person.shareId}`}>
          {person.name}
        </Link>
        {person.label && <span className="muted"> · {person.label}</span>}
      </td>
      <td>{person.shares.join(', ')}</td>
      <td>
        {person.privateAccount ? (
          <span className="muted">Shows once they’ve used the app</span>
        ) : last && lastDay ? (
          <>
            {lastSessionWords(last.day)} <span className="muted">· {last.name}</span>
            <span className="visually-hidden"> on {formatDay(lastDay)}</span>
          </>
        ) : (
          <span className="muted">No sessions yet</span>
        )}
      </td>
      <td className={styles.number}>{weekWords(person.sessionsThisWeek, person.weeklyTarget)}</td>
      <td className={styles.number}>{person.recordsThisWeek}</td>
      <td className="muted">{person.lastViewedAt ? formatDay(new Date(person.lastViewedAt)) : 'Not yet'}</td>
      <td>
        <Button variant="ghost" onClick={() => setConfirming(true)}>
          Remove
        </Button>
        {confirming && (
          <ConfirmDialog
            title={`Stop following ${person.name}?`}
            confirm="Remove"
            cancel="Keep"
            onCancel={() => setConfirming(false)}
            onConfirm={() => {
              remove.mutate(person.shareId);
              setConfirming(false);
            }}
          >
            Their sharing with you ends. Nothing of theirs changes.
          </ConfirmDialog>
        )}
      </td>
    </tr>
  );
}

/** Add someone (FR-SHR-02): the code and its link, and making a new one with its ask. */
function CodeCard() {
  const people = usePeople();
  const [making, setMaking] = useState(false);
  const [copied, setCopied] = useState<string | null>(null);
  const code = people.data?.code ?? null;
  const copy = (text: string, what: string) => {
    void navigator.clipboard?.writeText(text).then(() => setCopied(what));
  };
  return (
    <GlassCard className={styles.card} aria-labelledby="code-title">
      <h2 id="code-title">Add someone</h2>
      {code ? (
        <>
          <p className="muted">
            Give them this code or link. Someone new joins Relentless with it; someone already on it adds it
            in Sharing. They choose what you see.
          </p>
          <div className={styles.row}>
            <span className={`${styles.code} ${styles.grow}`}>{code.code}</span>
            <Button variant="ghost" icon={<Copy aria-hidden />} onClick={() => copy(code.code, 'code')}>
              {copied === 'code' ? 'Copied' : 'Copy code'}
            </Button>
          </div>
          <div className={styles.row}>
            <span className={`caption muted ${styles.grow}`}>{codeLink(code.code)}</span>
            <Button
              variant="ghost"
              icon={<Copy aria-hidden />}
              onClick={() => copy(codeLink(code.code), 'link')}
            >
              {copied === 'link' ? 'Copied' : 'Copy link'}
            </Button>
          </div>
          <p className="caption muted">Asks for {askWords(code)}.</p>
        </>
      ) : (
        <p className="muted">Make a code to give the people you look after.</p>
      )}
      {making ? (
        <NewCode current={code} onDone={() => setMaking(false)} />
      ) : (
        <div className={settings.formActions}>
          <Button onClick={() => setMaking(true)}>{code ? 'Make a new code' : 'Make a code'}</Button>
        </div>
      )}
    </GlassCard>
  );
}

function askWords(code: PeopleCode): string {
  const parts = code.categories.map((c) => c.name);
  if (code.body) parts.push('Body measurements');
  return parts.join(', ');
}

function NewCode({ current, onDone }: { current: PeopleCode | null; onDone: () => void }) {
  const options = useAskOptions();
  const make = useNewCode();
  const [keys, setKeys] = useState(() => new Set(current?.categories.map((c) => c.key) ?? []));
  const [body, setBody] = useState(current?.body ?? false);
  return (
    <form
      className={styles.panel}
      onSubmit={(e: FormEvent) => {
        e.preventDefault();
        make.mutate({ categoryKeys: [...keys], body }, { onSuccess: onDone });
      }}
    >
      <fieldset className={styles.choices}>
        <legend className="label">Ask for</legend>
        {(options.data ?? []).map((option) => (
          <label key={option.key} className={styles.choice}>
            <input
              type="checkbox"
              checked={keys.has(option.key)}
              onChange={() => {
                const next = new Set(keys);
                if (!next.delete(option.key)) next.add(option.key);
                setKeys(next);
              }}
            />
            <span>{option.name}</span>
          </label>
        ))}
        <label className={styles.choice}>
          <input type="checkbox" checked={body} onChange={(e) => setBody(e.target.checked)} />
          <span>Body measurements</span>
        </label>
      </fieldset>
      <p className="caption muted">
        It’s a suggestion: each person decides what you see.
        {current ? ' Your old code stops letting anyone new in; people already sharing stay.' : ''}
      </p>
      {make.isError && <p className={settings.problem}>{sharingProblem(make.error)}</p>}
      <div className={settings.formActions}>
        <Button type="button" variant="ghost" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" variant="primary" disabled={keys.size === 0 || make.isPending}>
          Make the code
        </Button>
      </div>
    </form>
  );
}

/** The Manager terms (FR-SHR-11), accepted before a code can be made. */
function TermsCard({ profile }: { profile: ManagerProfile }) {
  const accept = useAcceptTerms();
  return (
    <GlassCard className={styles.card} aria-labelledby="terms-title">
      <h2 id="terms-title">Manager terms</h2>
      <p>Before you make a code, agree to these:</p>
      <ul>
        <li>Use what people share only to support them.</li>
        <li>Don’t copy it out, pass it on or use it for marketing.</li>
        <li>Keep your account to yourself.</li>
        <li>Follow the privacy law where you work.</li>
        <li>Stop when someone asks.</li>
      </ul>
      {accept.isError && <p className={settings.problem}>{sharingProblem(accept.error)}</p>}
      <div className={settings.formActions}>
        <Button
          variant="primary"
          disabled={accept.isPending}
          onClick={() => accept.mutate(profile.termsVersion)}
        >
          I agree
        </Button>
      </div>
    </GlassCard>
  );
}

/** "Use Relentless for yourself", for a manager here only for their people (FR-SHR-01). */
function YourselfCard() {
  const set = useSetManagerOnly();
  return (
    <GlassCard className={styles.card} aria-labelledby="yourself-title">
      <h2 id="yourself-title">Use Relentless for yourself</h2>
      <p className="muted">
        You’re here for the people you look after. Set up your own health, goals and devices too, and People
        stays in the menu. The phone app walks you through it.
      </p>
      {set.isError && <p className={settings.problem}>{sharingProblem(set.error)}</p>}
      <div className={settings.formActions}>
        <Button disabled={set.isPending} onClick={() => set.mutate(false)}>
          Use Relentless for yourself
        </Button>
      </div>
    </GlassCard>
  );
}

/** The name and title people see (FR-SHR-01). */
function ProfileCard({ profile }: { profile: ManagerProfile }) {
  const save = useSaveManager();
  const [name, setName] = useState(profile.displayName);
  const [title, setTitle] = useState(profile.title);
  const changed = name.trim() !== profile.displayName || title.trim() !== profile.title;
  return (
    <GlassCard className={styles.card} aria-labelledby="profile-title">
      <h2 id="profile-title">How people see you</h2>
      <form
        className={styles.panel}
        onSubmit={(e: FormEvent) => {
          e.preventDefault();
          save.mutate({ displayName: name.trim(), title: title.trim() });
        }}
      >
        <label className={settings.field}>
          <span className="label">Name</span>
          <input
            className={settings.input}
            value={name}
            maxLength={60}
            onChange={(e) => setName(e.target.value)}
          />
        </label>
        <label className={settings.field}>
          <span className="label">Title</span>
          <input
            className={settings.input}
            value={title}
            maxLength={60}
            list="manager-titles"
            onChange={(e) => setTitle(e.target.value)}
          />
          <datalist id="manager-titles">
            {profile.titleSuggestions.map((t) => (
              <option key={t} value={t} />
            ))}
          </datalist>
        </label>
        {save.isError && <p className={settings.problem}>{sharingProblem(save.error)}</p>}
        <div className={settings.formActions}>
          <Button type="submit" disabled={!changed || !name.trim() || save.isPending}>
            Save
          </Button>
        </div>
      </form>
    </GlassCard>
  );
}
