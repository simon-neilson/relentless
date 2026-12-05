import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { GlassCard } from '../../ui/GlassCard';
import { adminKeys } from './data';
import styles from './Admin.module.css';

type AppVersion = components['schemas']['AdminAppVersion'];

const versionsKey = [...adminKeys.all, 'app-versions'] as const;

const NAMES: Record<string, string> = {
  android: 'Phone app (Android)',
  wear: 'Watch app',
  ios: 'iPhone app',
};

function nameOf(platform: string | undefined): string {
  return NAMES[platform ?? ''] ?? platform ?? '';
}

/** What an admin is about to do to an app's minimum. */
type Change = { app: AppVersion; build: number | null };

/**
 * App versions (FR-ADM-20, D79): the latest published build of each app, and the oldest that still
 * works with the server. A build below the minimum is stopped until it's updated; one that's only
 * behind the latest gets a nudge. Setting a minimum takes effect within a minute, with no release.
 */
export function AppVersionsView() {
  const queries = useQueryClient();
  const versions = useQuery({
    queryKey: versionsKey,
    queryFn: async () => data(await api.GET('/api/v1/admin/app-versions')),
  });
  const [change, setChange] = useState<Change>();
  const [typing, setTyping] = useState<AppVersion>();
  const [error, setError] = useState<string>();

  const save = useMutation({
    mutationFn: async (next: Change) =>
      data(
        await api.PUT('/api/v1/admin/app-versions/{platform}', {
          params: { path: { platform: next.app.platform ?? '' } },
          body: { minimumBuild: next.build },
        }),
      ),
    onSuccess: (page) => {
      setChange(undefined);
      setTyping(undefined);
      setError(undefined);
      queries.setQueryData(versionsKey, page);
    },
    onError: (e) => setError(e instanceof Error ? e.message : "That didn't work."),
  });

  // Only apps with something published or a minimum: the iPhone's comes later (FR-UPD-07).
  const rows = (versions.data?.apps ?? []).filter(
    (a) => a.latest != null || a.minimumBuild != null || a.platform !== 'ios',
  );

  return (
    <GlassCard>
      <div className={styles.cardHead}>
        <h2>App versions</h2>
        <span className={styles.sub}>
          Builds older than the minimum are stopped until they update; builds behind the latest are nudged.
        </span>
      </div>
      <table className={styles.table}>
        <thead>
          <tr>
            <th scope="col">App</th>
            <th scope="col">Latest published</th>
            <th scope="col">Minimum in config</th>
            <th scope="col">Minimum set here</th>
            <th scope="col">In force</th>
            <th scope="col">Actions</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((app) => (
            <tr key={app.platform ?? ''}>
              <th scope="row">{nameOf(app.platform)}</th>
              <td>
                {app.latest ? (
                  <>
                    {app.latest.version ?? ''} ({app.latest.build})
                    {app.latest.builtAt && (
                      <span className={styles.demoSummary}>
                        {new Date(app.latest.builtAt).toLocaleString()}
                        {app.latest.commit ? ` · ${app.latest.commit}` : ''}
                      </span>
                    )}
                  </>
                ) : (
                  'Not known'
                )}
              </td>
              <td>{(app.floorBuild ?? 0) > 0 ? app.floorBuild : 'None'}</td>
              <td>
                {app.setBuild ?? 'None'}
                {app.setAt && (
                  <span className={styles.demoSummary}>{new Date(app.setAt).toLocaleString()}</span>
                )}
              </td>
              <td>{app.minimumBuild ?? 'None'}</td>
              <td>
                <div className={styles.demoActions}>
                  <Button
                    variant="ghost"
                    disabled={app.latest?.build == null || app.setBuild === app.latest.build}
                    onClick={() => app.latest?.build != null && setChange({ app, build: app.latest.build })}
                  >
                    Require the latest
                  </Button>
                  <Button variant="ghost" disabled={!app.latest} onClick={() => setTyping(app)}>
                    Set a build
                  </Button>
                  <Button
                    variant="ghost"
                    disabled={app.setBuild == null}
                    onClick={() => setChange({ app, build: null })}
                  >
                    Don’t require one
                  </Button>
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {error && (
        <p className={styles.warn} role="alert">
          {error}
        </p>
      )}
      {typing && (
        <BuildForm
          key={typing.platform ?? ''}
          app={typing}
          busy={save.isPending}
          onSave={(build) => setChange({ app: typing, build })}
          onCancel={() => setTyping(undefined)}
        />
      )}
      {change && (
        <ConfirmDialog
          title={
            change.build == null
              ? `Stop requiring a build of the ${nameOf(change.app.platform).toLowerCase()}?`
              : `Require build ${change.build} or later?`
          }
          confirm={change.build == null ? 'Stop requiring it' : 'Require it'}
          cancel="Cancel"
          onConfirm={() => save.mutate(change)}
          onCancel={() => setChange(undefined)}
        >
          {change.build == null
            ? (change.app.floorBuild ?? 0) > 0
              ? `The minimum in the server's configuration, build ${change.app.floorBuild}, still applies.`
              : 'No build will be stopped. Older ones are still nudged to update.'
            : 'Older builds are stopped within a minute, until they update. A session under way finishes first, and nothing on the phone is lost.'}
        </ConfirmDialog>
      )}
    </GlassCard>
  );
}

function BuildForm({
  app,
  busy,
  onSave,
  onCancel,
}: {
  app: AppVersion;
  busy: boolean;
  onSave: (build: number) => void;
  onCancel: () => void;
}) {
  const [text, setText] = useState(String(app.setBuild ?? app.latest?.build ?? ''));
  const build = Number(text);
  const valid =
    Number.isInteger(build) && build > 0 && (app.latest?.build == null || build <= app.latest.build);

  function submit(event: FormEvent) {
    event.preventDefault();
    if (valid) onSave(build);
  }

  return (
    <form className={styles.demoForm} onSubmit={submit}>
      <h3>Minimum build of the {nameOf(app.platform).toLowerCase()}</h3>
      <p className="muted">
        A build number, no newer than the latest published ({app.latest?.build}). The build label on a
        screenshot shows it after the +.
      </p>
      <label className={styles.demoField}>
        <span>Build</span>
        <input inputMode="numeric" value={text} onChange={(e) => setText(e.target.value.trim())} required />
      </label>
      <div className={styles.demoActions}>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
        <Button variant="primary" type="submit" disabled={busy || !valid}>
          Set
        </Button>
      </div>
    </form>
  );
}
