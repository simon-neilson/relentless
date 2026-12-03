import { useEffect, useState } from 'react';
import { UserRound } from 'lucide-react';
import { session, TooManyDemoSignInsError, type DemoProfile } from './session';
import styles from './SignInPage.module.css';

/**
 * Try a demo (FR-ACC-12): the made-up people anyone can open, one shared account each, with no
 * password. Shown open when the page is the demo link, `/demo`.
 */
export function DemoChooser({
  sharedComputer,
  initiallyOpen,
}: {
  sharedComputer: boolean;
  initiallyOpen: boolean;
}) {
  const [open, setOpen] = useState(initiallyOpen);
  const [profiles, setProfiles] = useState<DemoProfile[]>();
  const [error, setError] = useState<string>();
  const [opening, setOpening] = useState<string>();

  useEffect(() => {
    let current = true;
    session
      .demoProfiles()
      .then((list) => current && setProfiles(list))
      .catch(() => current && setProfiles([]));
    return () => {
      current = false;
    };
  }, []);

  if (!profiles || profiles.length === 0) return null;

  async function openProfile(profile: DemoProfile) {
    setOpening(profile.id);
    setError(undefined);
    try {
      await session.signInToDemo(profile.id, sharedComputer);
    } catch (e) {
      setError(
        e instanceof TooManyDemoSignInsError
          ? 'Too many demo sign-ins from here for now. Try again in an hour.'
          : "That demo didn't open. Check your connection and try again.",
      );
    } finally {
      setOpening(undefined);
    }
  }

  if (!open) {
    return (
      <button type="button" className={styles.demoLink} onClick={() => setOpen(true)}>
        Try a demo, no sign-in needed
      </button>
    );
  }

  return (
    <section className={styles.demo} aria-labelledby="demo-title">
      <h2 id="demo-title" className={styles.demoTitle}>
        Try a demo
      </h2>
      <p className={`${styles.demoLine} muted`}>
        Made-up people with months of data. Each is one account shared by everyone who opens it, so what you
        change stays.
      </p>
      <ul className={styles.demoList}>
        {profiles.map((profile) => (
          <li key={profile.id}>
            <button
              type="button"
              className={styles.demoProfile}
              onClick={() => void openProfile(profile)}
              disabled={opening !== undefined}
              aria-busy={opening === profile.id}
            >
              <UserRound aria-hidden />
              <span>
                <span className={styles.demoName}>{profile.name}</span>
                <span className={`${styles.demoSummary} muted`}>{profile.summary}</span>
              </span>
            </button>
          </li>
        ))}
      </ul>
      {error && (
        <p className={styles.error} role="alert">
          {error}
        </p>
      )}
    </section>
  );
}
