import { useRef, useState, type FormEvent } from 'react';
import { Check, RefreshCw, X } from 'lucide-react';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { GlassCard } from '../../ui/GlassCard';
import { StatusChip } from '../../ui/StatusChip';
import { problemText } from '../photos/data';
import { ago } from './data';
import {
  FEATURE_GROUPS,
  TIER_NAMES,
  TIERS,
  failureWords,
  listModels,
  useCancelOwnAiAttempt,
  useConnectOwnAi,
  useDisconnectOwnAi,
  useOwnAi,
  useRecheckOwnAi,
  whereItRuns,
  whereWords,
  type OwnAiConnection,
  type OwnAiModelAbilities,
  type OwnAiProvider,
  type OwnAiStatus,
  type Tier,
} from './ownAi';
import styles from './Settings.module.css';

/**
 * Your own AI on the web (FR-OWN-11): which AI runs the coach, and connecting, checking, changing
 * or disconnecting the person's own. Shown only while the server's switch is on.
 */
export function OwnAiCard() {
  const status = useOwnAi();
  const [changing, setChanging] = useState(false);
  // Remounting the form clears it when a first connect is cancelled.
  const [formKey, setFormKey] = useState(0);
  const [notice, setNotice] = useState<string | null>(null);
  const s = status.data;
  if (!s?.enabled) return null;
  const connection = s.connection ?? null;

  return (
    <GlassCard className={styles.card} aria-labelledby="own-ai-title">
      <header className={styles.cardHead}>
        <div className={styles.grow}>
          <h2 id="own-ai-title" className={styles.cardTitle}>
            Your own AI
          </h2>
          <p className="muted">
            {connection
              ? `Your coach runs on ${connection.providerLabel ?? ''}.`
              : 'Relentless’s AI runs your coach. Connect your own account with an AI provider to run it there instead: your provider bills you for what you use, and the monthly AI budget doesn’t apply to it.'}
          </p>
        </div>
        {connection && !changing && <StatusChip tone="good">Connected</StatusChip>}
      </header>
      {notice && (
        <p className="caption" role="status">
          {notice}
        </p>
      )}
      {connection && !changing ? (
        <Connected
          status={s}
          connection={connection}
          onChange={() => {
            setNotice(null);
            setChanging(true);
          }}
        />
      ) : (
        <ConnectForm
          key={formKey}
          status={s}
          onDone={() => setChanging(false)}
          // Nothing is saved: back to the saved connection, or an empty form.
          onCancel={() => {
            setNotice(null);
            if (connection) setChanging(false);
            else setFormKey((k) => k + 1);
          }}
          onCancelTooLate={() => {
            setChanging(false);
            setNotice(
              'It had already connected before you cancelled. Disconnect it below if you don’t want it.',
            );
          }}
        />
      )}
    </GlassCard>
  );
}

const when = (at: string) => ago(new Date(at));

function lastCalls(c: OwnAiConnection): string {
  const ok = c.lastOkAt ? new Date(c.lastOkAt) : null;
  const failed = c.lastFailureAt ? new Date(c.lastFailureAt) : null;
  const key = c.keyLast4 ? `Key ending ${c.keyLast4}` : null;
  let calls = 'No calls yet';
  if (failed && (!ok || failed > ok)) {
    calls = `Last call failed ${when(c.lastFailureAt!)}: ${failureWords(c.lastFailure)}`;
  } else if (ok) {
    calls = `Last call worked ${when(c.lastOkAt!)}`;
  }
  return [key, calls].filter(Boolean).join(' · ');
}

function Connected({
  status,
  connection: c,
  onChange,
}: {
  status: OwnAiStatus;
  connection: OwnAiConnection;
  onChange: () => void;
}) {
  const recheck = useRecheckOwnAi();
  const disconnect = useDisconnectOwnAi();
  const [confirming, setConfirming] = useState(false);
  const label = c.providerLabel ?? c.provider ?? '';
  const readsDocuments = status.providers?.find((p) => p.id === c.provider)?.documents ?? false;
  const busy = recheck.isPending || disconnect.isPending;

  return (
    <>
      <p className="caption muted">{lastCalls(c)}</p>
      <h3 className="label">What each model can do</h3>
      <ul className={styles.rows}>
        {TIERS.map((tier) => (
          <li key={tier} className={styles.row}>
            <div className={styles.rowText}>
              <span className={styles.rowLabel}>
                {TIER_NAMES[tier].name} · {c.models?.[tier]}
              </span>
              <Abilities abilities={c.checks?.[tier]} />
            </div>
          </li>
        ))}
      </ul>
      <p className="caption muted">{c.checkedAt ? `Checked ${when(c.checkedAt)}` : 'Not checked yet'}</p>
      <h3 className="label">What runs where</h3>
      <ul className={styles.rows}>
        {FEATURE_GROUPS.map(({ need, features }) => (
          <li key={need} className={styles.row}>
            <div className={styles.rowText}>
              <span className={styles.rowLabel}>{features}</span>
              <span className="caption muted">{whereWords(whereItRuns(need, c, readsDocuments), label)}</span>
            </div>
          </li>
        ))}
      </ul>
      <p className="caption muted">
        {c.whenUnable === 'OFF'
          ? 'What your AI can’t do is turned off, and says so. Nothing goes to Relentless’s AI.'
          : 'What your AI can’t do runs on Relentless’s AI, under your monthly AI budget.'}
      </p>
      {recheck.isError && (
        <p className={styles.problem}>{problemText(recheck.error, 'The check couldn’t run.')}</p>
      )}
      {disconnect.isError && <p className={styles.problem}>That couldn’t disconnect. Try again.</p>}
      <div className={styles.formActions}>
        <Button
          variant="ghost"
          icon={<RefreshCw aria-hidden />}
          disabled={busy}
          onClick={() => recheck.mutate()}
        >
          {recheck.isPending ? 'Checking…' : 'Check again'}
        </Button>
        <Button variant="ghost" disabled={busy} onClick={onChange}>
          Change
        </Button>
        <Button disabled={busy} onClick={() => setConfirming(true)}>
          Disconnect
        </Button>
      </div>
      {confirming && (
        <ConfirmDialog
          title={`Disconnect ${label}?`}
          confirm="Disconnect"
          cancel="Cancel"
          onCancel={() => setConfirming(false)}
          onConfirm={() => {
            setConfirming(false);
            disconnect.mutate();
          }}
        >
          Your key is erased at once, and Relentless’s AI runs your coach again.
        </ConfirmDialog>
      )}
    </>
  );
}

/** Each ability with a tick or a cross and its name, so colour is never the only signal. */
function Abilities({ abilities: a }: { abilities: OwnAiModelAbilities | undefined }) {
  const all: [string, boolean][] = [
    ['Answers', !!a?.answers],
    ['Uses your data', !!a?.tools],
    ['Reads photos', !!a?.images],
    ['Structured answers', !!a?.structured],
  ];
  return (
    <span className={styles.abilities}>
      {all.map(([name, can]) => (
        <span key={name} className={can ? styles.can : styles.cant}>
          {can ? <Check aria-hidden /> : <X aria-hidden />}
          <span className="visually-hidden">{can ? 'Can: ' : 'Can’t: '}</span>
          {name}
        </span>
      ))}
    </span>
  );
}

interface Draft {
  provider: string;
  apiKey: string;
  baseUrl: string;
  models: Record<Tier, string>;
  whenUnable: 'RELENTLESS' | 'OFF';
  agreed: boolean;
}

function draftOf(status: OwnAiStatus): Draft {
  const c = status.connection ?? null;
  return {
    provider: c?.provider ?? '',
    apiKey: '',
    baseUrl: c?.baseUrl ?? '',
    models: {
      quick: c?.models?.quick ?? '',
      everyday: c?.models?.everyday ?? '',
      strongest: c?.models?.strongest ?? '',
    },
    whenUnable: c?.whenUnable ?? 'RELENTLESS',
    agreed: false,
  };
}

function ConnectForm({
  status,
  onDone,
  onCancel,
  onCancelTooLate,
}: {
  status: OwnAiStatus;
  onDone: () => void;
  onCancel: () => void;
  onCancelTooLate: () => void;
}) {
  const [draft, setDraft] = useState(() => draftOf(status));
  const [listed, setListed] = useState<string[] | null>(null);
  const [listProblem, setListProblem] = useState<string | null>(null);
  const connect = useConnectOwnAi();
  const cancelAttempt = useCancelOwnAiAttempt();
  // The attempt running, so Cancel can stop it while its check runs.
  const attempt = useRef<string | null>(null);
  const providers = status.providers ?? [];
  const provider: OwnAiProvider | undefined = providers.find((p) => p.id === draft.provider);
  const saved = status.connection ?? null;
  const keepsKey = !!saved && saved.provider === draft.provider && !!saved.keyLast4;
  const address = provider?.needsAddress ? draft.baseUrl.trim() || null : null;
  const key = draft.apiKey.trim() || null;
  const ready =
    !!provider &&
    draft.agreed &&
    (!provider.needsAddress || !!address) &&
    (!provider.keyRequired || !!key || keepsKey) &&
    TIERS.every((t) => draft.models[t].trim());

  const choose = (p: OwnAiProvider) => {
    if (p.id === draft.provider) return;
    setListed(null);
    setListProblem(null);
    connect.reset();
    // A new provider is a new consent (FR-OWN-08).
    setDraft({
      ...draft,
      provider: p.id ?? '',
      apiKey: '',
      baseUrl: '',
      agreed: false,
      models: {
        quick: p.suggested?.quick ?? '',
        everyday: p.suggested?.everyday ?? '',
        strongest: p.suggested?.strongest ?? '',
      },
    });
  };

  const fetchModels = async () => {
    setListProblem(null);
    try {
      const models = await listModels(draft.provider, address, key);
      setListed(models);
      if (!models.length)
        setListProblem('Your provider didn’t list its models. Type a model’s name instead.');
    } catch (error) {
      setListProblem(problemText(error, 'The models couldn’t be listed.'));
    }
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!ready || !provider) return;
    const attemptId = crypto.randomUUID();
    attempt.current = attemptId;
    connect.mutate(
      {
        provider: draft.provider,
        baseUrl: address,
        apiKey: key,
        models: {
          quick: draft.models.quick.trim(),
          everyday: draft.models.everyday.trim(),
          strongest: draft.models.strongest.trim(),
        },
        whenUnable: draft.whenUnable,
        consentVersion: status.consentVersion ?? 1,
        attemptId,
      },
      {
        onSuccess: () => {
          if (attempt.current === attemptId) onDone();
        },
        onSettled: () => {
          if (attempt.current === attemptId) attempt.current = null;
        },
      },
    );
  };

  const cancel = () => {
    const running = attempt.current;
    if (!running) {
      onCancel();
      return;
    }
    attempt.current = null;
    connect.reset();
    cancelAttempt.mutate(running, {
      onSuccess: (ended) => (ended === 'saved' ? onCancelTooLate() : onCancel()),
    });
  };

  return (
    <form className={styles.ownAiForm} onSubmit={submit}>
      <fieldset className={styles.fieldset}>
        <legend className="label">1. Provider</legend>
        {providers.map((p) => (
          <label key={p.id} className={styles.choice}>
            <input
              type="radio"
              name="own-ai-provider"
              checked={p.id === draft.provider}
              onChange={() => choose(p)}
            />
            <span className={styles.rowText}>
              <span className={styles.rowLabel}>{p.label}</span>
              <span className="caption muted">
                {p.needsAddress
                  ? 'Any server that speaks the OpenAI Chat Completions API, such as Ollama, vLLM or LM Studio'
                  : `${p.family} models, on your own key`}
              </span>
            </span>
          </label>
        ))}
      </fieldset>

      {provider && (
        <>
          <fieldset className={styles.fieldset}>
            <legend className="label">{provider.needsAddress ? '2. Your server' : '2. Your key'}</legend>
            {provider.needsAddress && (
              <label className={styles.field}>
                <span className="label">Server address</span>
                <input
                  className={styles.input}
                  type="url"
                  placeholder="https://"
                  value={draft.baseUrl}
                  onChange={(e) => setDraft({ ...draft, baseUrl: e.target.value })}
                />
              </label>
            )}
            {provider.needsAddress && (
              <span className="caption muted">
                Only https, and only public addresses. For a model on your own computer, set up an HTTPS
                tunnel, such as Cloudflare Tunnel or Tailscale Funnel, and paste its address.
              </span>
            )}
            <label className={styles.field}>
              <span className="label">
                {provider.keyRequired ? 'API key' : 'API key (if your server needs one)'}
              </span>
              <input
                className={styles.input}
                type="password"
                autoComplete="off"
                value={draft.apiKey}
                placeholder={keepsKey ? `Leave empty to keep the key ending ${saved?.keyLast4}` : undefined}
                onChange={(e) => setDraft({ ...draft, apiKey: e.target.value })}
              />
            </label>
            <span className="caption muted">
              Your key is encrypted on the server and never shown again, only its last four characters.
              {provider.keyUrl && (
                <>
                  {' '}
                  Make one at{' '}
                  <a href={provider.keyUrl} target="_blank" rel="noreferrer noopener">
                    {provider.keyUrl}
                  </a>
                  .
                </>
              )}
            </span>
          </fieldset>

          <fieldset className={styles.fieldset}>
            <legend className="label">3. Models</legend>
            <p className="caption muted">
              Three models, one for each kind of task. Your provider’s suggestions are filled in. One model
              can do all three.
            </p>
            {TIERS.map((tier) => (
              <div key={tier} className={styles.field}>
                <label className={styles.field}>
                  <span className="label">{TIER_NAMES[tier].name}</span>
                  <input
                    className={styles.input}
                    list="own-ai-models"
                    aria-describedby={`own-ai-${tier}-use`}
                    value={draft.models[tier]}
                    onChange={(e) =>
                      setDraft({ ...draft, models: { ...draft.models, [tier]: e.target.value } })
                    }
                  />
                </label>
                <span id={`own-ai-${tier}-use`} className="caption muted">
                  {TIER_NAMES[tier].use}
                </span>
              </div>
            ))}
            <datalist id="own-ai-models">
              {(listed ?? []).map((m) => (
                <option key={m} value={m} />
              ))}
            </datalist>
            <div>
              <Button type="button" variant="ghost" onClick={() => void fetchModels()}>
                {listed ? 'List the models again' : 'List your provider’s models'}
              </Button>
            </div>
            {listProblem && <p className={styles.problem}>{listProblem}</p>}
          </fieldset>

          <fieldset className={styles.fieldset}>
            <legend className="label">4. When your AI can’t do something</legend>
            <label className={styles.choice}>
              <input
                type="radio"
                name="own-ai-when-unable"
                checked={draft.whenUnable === 'RELENTLESS'}
                onChange={() => setDraft({ ...draft, whenUnable: 'RELENTLESS' })}
              />
              <span className={styles.rowText}>
                <span className={styles.rowLabel}>Use Relentless’s AI for these</span>
                <span className="caption muted">
                  They run on Relentless’s AI, under your monthly AI budget.
                </span>
              </span>
            </label>
            <label className={styles.choice}>
              <input
                type="radio"
                name="own-ai-when-unable"
                checked={draft.whenUnable === 'OFF'}
                onChange={() => setDraft({ ...draft, whenUnable: 'OFF' })}
              />
              <span className={styles.rowText}>
                <span className={styles.rowLabel}>Turn them off</span>
                <span className="caption muted">
                  They’re turned off, and say so. Nothing goes to Relentless’s AI.
                </span>
              </span>
            </label>
          </fieldset>

          <fieldset className={styles.fieldset}>
            <legend className="label">5. Your consent</legend>
            <p className="caption">
              Your context, your logs and what the coach looks up will be sent to {provider.label} under your
              own account and its terms. Relentless doesn’t control what {provider.label} keeps. If you chose
              Relentless’s AI for what yours can’t do, that still goes to Anthropic.
            </p>
            <label className={styles.choice}>
              <input
                type="checkbox"
                checked={draft.agreed}
                onChange={(e) => setDraft({ ...draft, agreed: e.target.checked })}
              />
              <span>I agree to send my data to {provider.label}</span>
            </label>
          </fieldset>

          {connect.isError && (
            <p className={styles.problem} role="alert">
              {problemText(connect.error, 'That couldn’t connect. Try again.')}
            </p>
          )}
          {connect.isPending && (
            <p className="caption muted">
              Checking each model with a few tiny requests on your key. This costs a fraction of a cent on
              your account.
            </p>
          )}
        </>
      )}
      <div className={styles.formActions}>
        <Button type="button" variant="ghost" disabled={cancelAttempt.isPending} onClick={cancel}>
          Cancel
        </Button>
        <Button type="submit" variant="primary" disabled={!ready || connect.isPending}>
          {connect.isPending ? 'Checking…' : 'Test and connect'}
        </Button>
      </div>
    </form>
  );
}
