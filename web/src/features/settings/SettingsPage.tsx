import {
  useEffect,
  useMemo,
  useRef,
  useState,
  type FormEvent,
  type KeyboardEvent,
  type ReactNode,
} from 'react';
import { useSearchParams } from 'react-router';
import { Download, Monitor, RotateCcw, Smartphone } from 'lucide-react';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { StatusChip } from '../../ui/StatusChip';
import {
  deviceLine,
  downloadExport,
  listText,
  numberProblem,
  parseList,
  useDevices,
  useProfile,
  useSaveProfile,
  useSaveSetting,
  useSettings,
  useSignOutDevices,
  type Profile,
  type ProfileChanges,
  type Setting,
} from './data';
import { useIsDemo } from '../../auth/demo';
import { CalendarFeedsCard } from './CalendarFeedsCard';
import { DefaultMacrosCard } from './DefaultMacrosCard';
import { MenuCard } from './MenuCard';
import { WhatsComingInCard } from '../metrics/WhatsComingInCard';
import { OwnAiCard } from './OwnAiCard';
import { YourKeyCard } from './YourKeyCard';
import { SharingCard } from '../sharing/SharingCard';
import { SettingsSearch } from './SettingsSearch';
import {
  advancedSettings,
  CATEGORY_LABELS,
  moreSettings,
  WEB_CATEGORIES,
  type CategoryId,
} from './settingsIndex';
import styles from './Settings.module.css';

const CHOICE_LABELS: Record<string, Record<string, string>> = {
  'photos.retention': { none: 'Not kept', '30d': 'For 30 days', forever: 'Kept' },
};

const WEEKDAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'] as const;

const titleCase = (word: string) => word.charAt(0) + word.slice(1).toLowerCase();

/** A setting's description without its spec references, which mean nothing here. */
export function plainDescription(text: string | undefined): string {
  return (text ?? '').replace(/\s*\((?:FR-|SPEC|§|Appendix)[^)]*\)/g, '').trim();
}

/** A group's heading from its key: "bodyPhotos" reads "Body photos". */
export function groupLabel(group: string): string {
  const words = group.replace(/([a-z])([A-Z])/g, '$1 $2').toLowerCase();
  return words === 'ai' ? 'AI' : words.charAt(0).toUpperCase() + words.slice(1);
}

/** How a setting's value reads: "On", "3 am", "For 30 days", "12.5". */
export function formatValue(setting: Setting, value: unknown): string {
  if (value == null) return 'Not set';
  if (setting.type === 'BOOLEAN') return value ? 'On' : 'Off';
  if (setting.key === 'day.cutoffHour') return hourLabel(Number(value));
  if (setting.type === 'CHOICE') return CHOICE_LABELS[setting.key ?? '']?.[String(value)] ?? String(value);
  if (setting.type === 'NUMBERS' || setting.type === 'STEPS') return listText(setting, value) || 'None';
  return String(value);
}

function hourLabel(hour: number): string {
  if (hour === 0) return 'Midnight';
  if (hour === 12) return 'Midday';
  return `${hour} am`;
}

function timeZones(current: string): string[] {
  const all = typeof Intl.supportedValuesOf === 'function' ? Intl.supportedValuesOf('timeZone') : [current];
  return all.includes(current) ? all : [current, ...all];
}

/**
 * Settings (WEB.md §4 "Everything else", FR-SET-01, FR-SET-02, FR-SET-08 to FR-SET-10, FR-WEB-04):
 * the phone's categories as a list beside the page, with Search settings above it (`/` reaches it),
 * and the chosen category's cards: at most a few sections, then More, its everyday settings. A
 * search result opens its category at the control, which glows (`?at=`).
 */
export default function SettingsPage() {
  const [params, setParams] = useSearchParams();
  const asked = params.get('c');
  const category = WEB_CATEGORIES.find((c) => c.id === asked)?.id ?? 'details';
  const choose = (id: CategoryId) => setParams({ c: id }, { replace: true });
  return (
    <Page title="Settings">
      <div className={styles.layout}>
        <nav className={styles.nav} aria-label="Settings categories">
          <SettingsSearch />
          <ul className={styles.categories}>
            {WEB_CATEGORIES.map((c) => (
              <li key={c.id}>
                <button
                  type="button"
                  className={styles.category}
                  aria-current={c.id === category ? 'page' : undefined}
                  onClick={() => choose(c.id)}
                >
                  {c.label}
                </button>
              </li>
            ))}
          </ul>
        </nav>
        <div className={styles.column}>
          <h2 className={styles.pageTitle}>{CATEGORY_LABELS[category]}</h2>
          <CategoryCards category={category} />
        </div>
      </div>
    </Page>
  );
}

/** A category's cards, then More (FR-SET-09). */
function CategoryCards({ category }: { category: CategoryId }) {
  // A demo account can't connect its own AI, change its key or sign other people out (FR-ACC-12).
  const demo = useIsDemo();
  switch (category) {
    case 'details':
      return (
        <>
          <AboutYou />
          <Anchor id="defaultMacros">
            <DefaultMacrosCard />
          </Anchor>
          <More category="details" />
        </>
      );
    case 'coach':
      return (
        <>
          {!demo && (
            <Anchor id="ownAi">
              <OwnAiCard />
            </Anchor>
          )}
          <More category="coach" />
        </>
      );
    case 'training':
      return (
        <>
          <Anchor id="menu">
            <MenuCard />
          </Anchor>
          <More category="training" />
          <p className="caption muted">Your sessions and training are set up on the phone.</p>
        </>
      );
    case 'devices':
      return (
        <>
          {!demo && (
            <Anchor id="calendarFeeds">
              <CalendarFeedsCard />
            </Anchor>
          )}
          <Anchor id="whatsComingIn">
            <WhatsComingInCard />
          </Anchor>
          <More category="devices" />
          <p className="caption muted">
            Health Connect, connected sources and the watch are set on the phone.
          </p>
        </>
      );
    case 'privacy':
      return (
        <>
          {!demo && (
            <Anchor id="yourKey">
              <YourKeyCard />
            </Anchor>
          )}
          {!demo && (
            <Anchor id="signedInDevices">
              <Devices />
            </Anchor>
          )}
          {!demo && (
            <Anchor id="sharing">
              <SharingCard />
            </Anchor>
          )}
          <Anchor id="export">
            <YourData />
          </Anchor>
          <More category="privacy" />
        </>
      );
    default:
      return (
        <>
          <Anchor id="everySetting">
            <EverySetting />
          </Anchor>
          <More category="help" />
        </>
      );
  }
}

/** The anchor named by `?at=`, or null. */
function useLanding(): string | null {
  return useSearchParams()[0].get('at');
}

/**
 * A control a search result can land on (FR-SET-08): opened with `?at=` its id, the page scrolls to
 * it and it glows for about 1.5 seconds, or shows a still edge when motion is reduced.
 */
export function Anchor({ id, children, as = 'div' }: { id: string; children: ReactNode; as?: 'div' | 'li' }) {
  const ref = useRef<HTMLElement>(null);
  const landed = useLanding() === id;
  useEffect(() => {
    if (landed) ref.current?.scrollIntoView?.({ block: 'center' });
  }, [landed]);
  const Tag = as;
  return (
    <Tag
      ref={ref as never}
      id={`at-${id}`}
      data-anchor={id}
      className={landed ? `${styles.anchor} ${styles.glow}` : styles.anchor}
    >
      {children}
    </Tag>
  );
}

function AboutYou() {
  const profile = useProfile();
  const save = useSaveProfile();
  return (
    <GlassCard className={styles.card} aria-labelledby="about-title">
      <h2 id="about-title" className={styles.cardTitle}>
        About you
      </h2>
      {profile.isPending && <p className="muted">Loading…</p>}
      {profile.isError && <p className="muted">Your profile couldn’t load.</p>}
      {profile.data && <ProfileForm key={profile.dataUpdatedAt} profile={profile.data} save={save} />}
    </GlassCard>
  );
}

interface ProfileDraft {
  preferredName: string;
  units: NonNullable<Profile['units']>;
  /** The unit gym weights are typed in, unless an exercise has its own (FR-TRN-49). */
  gymWeightUnit: 'KG' | 'LB';
  /** The unit weigh-ins, the weight trend and weight goals show in (FR-MEAS-02). */
  bodyWeightUnit: 'KG' | 'LB';
  weekStart: NonNullable<Profile['weekStart']>;
  timezone: string;
  heightCm: string;
  dob: string;
  sex: '' | 'FEMALE' | 'MALE';
}

function draftOf(profile: Profile): ProfileDraft {
  return {
    preferredName: profile.preferredName ?? '',
    units: profile.units ?? 'METRIC',
    gymWeightUnit: profile.gymWeightUnit ?? 'KG',
    bodyWeightUnit: profile.bodyWeightUnit ?? 'KG',
    weekStart: profile.weekStart ?? 'MONDAY',
    timezone: profile.timezone ?? 'UTC',
    heightCm: profile.heightCm == null ? '' : String(profile.heightCm),
    dob: profile.dob ?? '',
    sex: profile.sex ?? '',
  };
}

/** Only the fields that changed, ready for PATCH /me. Cleared fields can't be unset, so they're left. */
export function profileChanges(before: ProfileDraft, after: ProfileDraft): ProfileChanges {
  const changes: ProfileChanges = {};
  const name = after.preferredName.trim();
  if (name && name !== before.preferredName.trim()) changes.preferredName = name;
  if (after.units !== before.units) changes.units = after.units;
  if (after.gymWeightUnit !== before.gymWeightUnit) changes.gymWeightUnit = after.gymWeightUnit;
  if (after.bodyWeightUnit !== before.bodyWeightUnit) changes.bodyWeightUnit = after.bodyWeightUnit;
  if (after.weekStart !== before.weekStart) changes.weekStart = after.weekStart;
  if (after.timezone !== before.timezone) changes.timezone = after.timezone;
  if (after.heightCm.trim() && after.heightCm !== before.heightCm) changes.heightCm = Number(after.heightCm);
  if (after.dob && after.dob !== before.dob) changes.dob = after.dob;
  if (after.sex && after.sex !== before.sex) changes.sex = after.sex;
  return changes;
}

function ProfileForm({ profile, save }: { profile: Profile; save: ReturnType<typeof useSaveProfile> }) {
  const initial = useMemo(() => draftOf(profile), [profile]);
  const [draft, setDraft] = useState(initial);
  const changes = profileChanges(initial, draft);
  const dirty = Object.keys(changes).length > 0;
  const height = Number(draft.heightCm);
  const heightProblem =
    draft.heightCm.trim() && (!Number.isFinite(height) || height < 50 || height > 272)
      ? 'Between 50 and 272 cm.'
      : null;
  const set = <K extends keyof ProfileDraft>(key: K, value: ProfileDraft[K]) =>
    setDraft((d) => ({ ...d, [key]: value }));

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (dirty && !heightProblem) save.mutate(changes);
  };

  return (
    <form className={styles.form} onSubmit={submit}>
      <Anchor id="details.name">
        <label className={styles.field}>
          <span className="label">Name</span>
          <input
            className={styles.input}
            value={draft.preferredName}
            maxLength={50}
            placeholder="What the coach calls you"
            onChange={(e) => set('preferredName', e.target.value)}
          />
        </label>
      </Anchor>
      <Anchor id="details.units">
        <div className={styles.field}>
          <span className="label">Units</span>
          <Segmented
            label="Units"
            size="small"
            segments={[
              { value: 'METRIC', label: 'Metric' },
              { value: 'IMPERIAL', label: 'Imperial' },
            ]}
            value={draft.units}
            onChange={(value) => set('units', value)}
          />
        </div>
      </Anchor>
      <Anchor id="details.gymWeight">
        <div className={styles.field}>
          <span className="label">Gym weights</span>
          <Segmented
            label="Gym weights"
            size="small"
            segments={[
              { value: 'KG', label: 'kg' },
              { value: 'LB', label: 'lb' },
            ]}
            value={draft.gymWeightUnit}
            onChange={(value) => set('gymWeightUnit', value)}
          />
          <span className="caption muted">
            What new sets are typed in. An exercise can have its own, for a machine stacked in pounds.
          </span>
        </div>
      </Anchor>
      <Anchor id="details.bodyWeight">
        <div className={styles.field}>
          <span className="label">Body weight</span>
          <Segmented
            label="Body weight"
            size="small"
            segments={[
              { value: 'KG', label: 'kg' },
              { value: 'LB', label: 'lb' },
            ]}
            value={draft.bodyWeightUnit}
            onChange={(value) => set('bodyWeightUnit', value)}
          />
          <span className="caption muted">Weigh-ins, your trend and weight goals show in this unit.</span>
        </div>
      </Anchor>
      <Anchor id="details.weekStart">
        <label className={styles.field}>
          <span className="label">Week starts on</span>
          <select
            className={styles.input}
            value={draft.weekStart}
            onChange={(e) => set('weekStart', e.target.value as ProfileDraft['weekStart'])}
          >
            {WEEKDAYS.map((day) => (
              <option key={day} value={day}>
                {titleCase(day)}
              </option>
            ))}
          </select>
        </label>
      </Anchor>
      <Anchor id="details.timezone">
        <label className={styles.field}>
          <span className="label">Time zone</span>
          <select
            className={styles.input}
            value={draft.timezone}
            onChange={(e) => set('timezone', e.target.value)}
          >
            {timeZones(draft.timezone).map((zone) => (
              <option key={zone} value={zone}>
                {zone.replace(/_/g, ' ')}
              </option>
            ))}
          </select>
        </label>
      </Anchor>
      <Anchor id="details.height">
        <label className={styles.field}>
          <span className="label">Height (cm)</span>
          <input
            className={styles.input}
            inputMode="decimal"
            value={draft.heightCm}
            aria-invalid={heightProblem ? true : undefined}
            aria-describedby={heightProblem ? 'height-problem' : undefined}
            onChange={(e) => set('heightCm', e.target.value)}
          />
          {heightProblem && (
            <span id="height-problem" className={styles.problem}>
              {heightProblem}
            </span>
          )}
        </label>
      </Anchor>
      <Anchor id="details.dob">
        <label className={styles.field}>
          <span className="label">Date of birth</span>
          <input
            className={styles.input}
            type="date"
            value={draft.dob}
            onChange={(e) => set('dob', e.target.value)}
          />
        </label>
      </Anchor>
      <Anchor id="details.sex">
        <label className={styles.field}>
          <span className="label">Sex, for the energy maths</span>
          <select
            className={styles.input}
            value={draft.sex}
            onChange={(e) => set('sex', e.target.value as ProfileDraft['sex'])}
          >
            {draft.sex === '' && <option value="">Not set</option>}
            <option value="FEMALE">Female</option>
            <option value="MALE">Male</option>
          </select>
        </label>
      </Anchor>
      <div className={styles.formActions}>
        {save.isError && <span className={styles.problem}>That couldn’t be saved. Try again.</span>}
        {save.isSuccess && !dirty && (
          <span className="muted" role="status">
            Saved
          </span>
        )}
        <Button variant="ghost" disabled={!dirty || save.isPending} onClick={() => setDraft(initial)}>
          Cancel
        </Button>
        <Button type="submit" variant="primary" disabled={!dirty || !!heightProblem || save.isPending}>
          {save.isPending ? 'Saving…' : 'Save'}
        </Button>
      </div>
    </form>
  );
}

/**
 * More: the category's everyday settings that have no card of their own (FR-SET-09), each named
 * and described by the server, so a new one shows here by itself.
 */
function More({ category, empty }: { category: CategoryId; empty?: string }) {
  const settings = useSettings();
  const list = moreSettings(settings.data?.settings ?? [], category);
  if (!list.length) return empty && settings.data ? <p className="muted">{empty}</p> : null;
  return (
    <GlassCard className={styles.card} aria-labelledby={`more-${category}`}>
      <h3 id={`more-${category}`} className={styles.cardTitle}>
        More
      </h3>
      <ul className={styles.rows}>
        {list.map((setting) => (
          <Anchor key={setting.key} id={`setting.${setting.key}`} as="li">
            <div className={styles.row}>
              <div className={styles.rowText}>
                <span className={styles.rowLabel} id={`setting-${setting.key}`}>
                  {setting.title ?? setting.key}
                </span>
                <span className="caption muted">{plainDescription(setting.description)}</span>
              </div>
              <SettingControl setting={setting} labelledBy={`setting-${setting.key}`} />
            </div>
          </Anchor>
        ))}
      </ul>
    </GlassCard>
  );
}

/** A setting's control, saved as soon as it changes, with Reset when it isn't the default. */
function SettingControl({ setting, labelledBy }: { setting: Setting; labelledBy: string }) {
  const save = useSaveSetting();
  const key = setting.key ?? '';
  const commit = (value: unknown) => save.mutate({ key, value });

  let control;
  if (setting.type === 'BOOLEAN') {
    const on = setting.value === true;
    control = (
      <button
        type="button"
        role="switch"
        aria-checked={on}
        aria-labelledby={labelledBy}
        className={styles.switch}
        disabled={save.isPending}
        onClick={() => commit(!on)}
      >
        <span className={styles.knob} />
      </button>
    );
  } else if (setting.type === 'CHOICE' || key === 'day.cutoffHour') {
    const choices =
      setting.type === 'CHOICE'
        ? (setting.choices ?? [])
        : Array.from({ length: (setting.max ?? 12) - (setting.min ?? 0) + 1 }, (_, i) =>
            String((setting.min ?? 0) + i),
          );
    control = (
      <select
        className={styles.input}
        aria-labelledby={labelledBy}
        value={String(setting.value ?? '')}
        disabled={save.isPending}
        onChange={(e) => commit(setting.type === 'CHOICE' ? e.target.value : Number(e.target.value))}
      >
        {choices.map((choice) => (
          <option key={choice} value={choice}>
            {formatValue(setting, setting.type === 'CHOICE' ? choice : Number(choice))}
          </option>
        ))}
      </select>
    );
  } else if (setting.type === 'NUMBERS' || setting.type === 'STEPS') {
    control = (
      <ListSetting
        key={JSON.stringify(setting.value)}
        setting={setting}
        labelledBy={labelledBy}
        onCommit={commit}
      />
    );
  } else {
    control = (
      <NumberSetting
        key={String(setting.value)}
        setting={setting}
        labelledBy={labelledBy}
        onCommit={commit}
      />
    );
  }

  return (
    <div className={styles.control}>
      {control}
      {setting.overridden && (
        <button
          type="button"
          className={styles.reset}
          title={`Back to the default, ${formatValue(setting, setting.defaultValue)}`}
          aria-label={`Reset to the default, ${formatValue(setting, setting.defaultValue)}`}
          disabled={save.isPending}
          onClick={() => commit(null)}
        >
          <RotateCcw aria-hidden />
        </button>
      )}
      {save.isError && <span className={styles.problem}>Not saved</span>}
    </div>
  );
}

function NumberSetting({
  setting,
  labelledBy,
  onCommit,
}: {
  setting: Setting;
  labelledBy: string;
  onCommit: (value: number | null) => void;
}) {
  const shown = setting.value == null ? '' : String(setting.value);
  const [raw, setRaw] = useState(shown);
  const problem = numberProblem(setting, raw);
  const commit = () => {
    if (problem || raw === shown) return;
    onCommit(raw.trim() === '' ? null : Number(raw));
  };
  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter') commit();
    if (event.key === 'Escape') setRaw(shown);
  };
  return (
    <span className={styles.numberWrap}>
      <input
        className={`${styles.input} ${styles.number}`}
        inputMode={setting.type === 'INTEGER' ? 'numeric' : 'decimal'}
        aria-labelledby={labelledBy}
        aria-invalid={problem ? true : undefined}
        value={raw}
        onChange={(e) => setRaw(e.target.value)}
        onBlur={commit}
        onKeyDown={onKeyDown}
      />
      {problem && <span className={styles.problem}>{problem}</span>}
    </span>
  );
}

/** A list setting typed as text, such as your plates or a warm-up ramp, saved on Enter or leaving it. */
function ListSetting({
  setting,
  labelledBy,
  onCommit,
}: {
  setting: Setting;
  labelledBy: string;
  onCommit: (value: unknown) => void;
}) {
  const shown = listText(setting, setting.value);
  const [raw, setRaw] = useState(shown);
  const parsed = parseList(setting, raw);
  const problem = 'problem' in parsed ? parsed.problem : null;
  const commit = () => {
    if ('problem' in parsed || raw === shown) return;
    onCommit(parsed.value);
  };
  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter') commit();
    if (event.key === 'Escape') setRaw(shown);
  };
  return (
    <span className={styles.numberWrap}>
      <input
        className={styles.input}
        aria-labelledby={labelledBy}
        aria-invalid={problem ? true : undefined}
        value={raw}
        onChange={(e) => setRaw(e.target.value)}
        onBlur={commit}
        onKeyDown={onKeyDown}
      />
      {problem && <span className={styles.problem}>{problem}</span>}
    </span>
  );
}

function Devices() {
  const devices = useDevices();
  const signOut = useSignOutDevices();
  const [confirming, setConfirming] = useState(false);
  const list = devices.data ?? [];
  const others = list.filter((d) => !d.current);

  return (
    <GlassCard className={styles.card} aria-labelledby="devices-title">
      <header className={styles.cardHead}>
        <h2 id="devices-title" className={styles.cardTitle}>
          Signed-in devices
        </h2>
      </header>
      {devices.isPending && <p className="muted">Loading…</p>}
      {devices.isError && <p className="muted">Your devices couldn’t load.</p>}
      <ul className={styles.rows}>
        {list.map((device) => {
          const Icon = device.kind === 'APP' ? Smartphone : Monitor;
          return (
            <li key={device.id} className={styles.row}>
              <Icon className={styles.deviceIcon} aria-hidden />
              <div className={styles.rowText}>
                <span className={styles.rowLabel}>{device.label}</span>
                <span className="caption muted">{deviceLine(device)}</span>
              </div>
              {device.current ? (
                <StatusChip tone="good">This one</StatusChip>
              ) : (
                <Button
                  variant="ghost"
                  disabled={signOut.isPending}
                  onClick={() => signOut.mutate([device.id!])}
                  aria-label={`Sign out ${device.label}`}
                >
                  Sign out
                </Button>
              )}
            </li>
          );
        })}
      </ul>
      {signOut.isError && <p className={styles.problem}>That couldn’t sign out. Try again.</p>}
      {others.length > 0 &&
        (confirming ? (
          <div className={styles.confirm} role="group" aria-label="Sign out everywhere else">
            <p>
              Sign out {others.length === 1 ? 'the other device' : `the other ${others.length} devices`}?
              They’ll need to sign in again.
            </p>
            <div className={styles.formActions}>
              <Button variant="ghost" onClick={() => setConfirming(false)}>
                Cancel
              </Button>
              <Button
                disabled={signOut.isPending}
                onClick={() =>
                  signOut.mutate(
                    others.map((d) => d.id!),
                    { onSuccess: () => setConfirming(false) },
                  )
                }
              >
                {signOut.isPending ? 'Signing out…' : 'Sign them out'}
              </Button>
            </div>
          </div>
        ) : (
          <div className={styles.formActions}>
            <Button onClick={() => setConfirming(true)}>Sign out everywhere else</Button>
          </div>
        ))}
    </GlassCard>
  );
}

function YourData() {
  const [state, setState] = useState<'idle' | 'working' | 'failed'>('idle');
  const download = async () => {
    setState('working');
    try {
      await downloadExport();
      setState('idle');
    } catch {
      setState('failed');
    }
  };
  return (
    <GlassCard className={styles.card} aria-labelledby="data-title">
      <header className={styles.cardHead}>
        <div className={styles.grow}>
          <h2 id="data-title" className={styles.cardTitle}>
            Your data
          </h2>
          <p className="muted">
            Everything you’ve logged, measured and told the coach, as one file. It goes straight to your
            downloads and isn’t kept in the browser.
          </p>
        </div>
        <Button
          icon={<Download aria-hidden />}
          disabled={state === 'working'}
          onClick={() => void download()}
        >
          {state === 'working' ? 'Preparing…' : 'Download all your data'}
        </Button>
      </header>
      {state === 'failed' && <p className={styles.problem}>The download couldn’t be prepared. Try again.</p>}
      <p className="caption muted">
        Deleting your account is done in the app, which asks you to sign in with Google again first.
      </p>
    </GlassCard>
  );
}

/**
 * Every setting (FR-SET-09): the advanced ones, the engine's parameters and the rest, each with its
 * default, by category. Search settings above finds them.
 */
function EverySetting() {
  const settings = useSettings();
  const all = advancedSettings(settings.data?.settings ?? []);
  const groups = new Map<string, Setting[]>();
  for (const s of all) {
    const group = CATEGORY_LABELS[(s.category?.toLowerCase() ?? 'help') as CategoryId];
    groups.set(group, [...(groups.get(group) ?? []), s]);
  }

  return (
    <GlassCard className={styles.card} aria-labelledby="every-title">
      <header className={styles.cardHead}>
        <div className={styles.grow}>
          <h3 id="every-title" className={styles.cardTitle}>
            Every setting
          </h3>
          <p className="muted">The engine’s parameters and the rest, each with its default.</p>
        </div>
      </header>
      {settings.isPending && <p className="muted">Loading…</p>}
      {all.length > 0 && (
        <table className={styles.table}>
          <colgroup>
            <col />
            <col className={styles.defaultCol} />
            <col className={styles.valueCol} />
          </colgroup>
          <thead>
            <tr>
              <th scope="col">Setting</th>
              <th scope="col">Default</th>
              <th scope="col">Value</th>
            </tr>
          </thead>
          {[...groups].map(([group, list]) => (
            <tbody key={group}>
              <tr>
                <th scope="rowgroup" colSpan={3} className={`label ${styles.group}`}>
                  {group}
                </th>
              </tr>
              {list.map((s) => (
                <EveryRow key={s.key} setting={s} />
              ))}
            </tbody>
          ))}
        </table>
      )}
    </GlassCard>
  );
}

function EveryRow({ setting: s }: { setting: Setting }) {
  const ref = useRef<HTMLTableRowElement>(null);
  const landed = useLanding() === `setting.${s.key}`;
  useEffect(() => {
    if (landed) ref.current?.scrollIntoView?.({ block: 'center' });
  }, [landed]);
  return (
    <tr ref={ref} data-anchor={`setting.${s.key}`} className={landed ? styles.glow : undefined}>
      <td>
        <span className={styles.rowLabel} id={`every-${s.key}`}>
          {s.title ?? (plainDescription(s.description) || s.key)}
        </span>
        <span className="caption muted">{plainDescription(s.description)}</span>
        <code className={styles.key}>{s.key}</code>
      </td>
      <td className="muted">{formatValue(s, s.defaultValue)}</td>
      <td>
        <SettingControl setting={s} labelledBy={`every-${s.key}`} />
      </td>
    </tr>
  );
}
