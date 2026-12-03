import { useEffect } from 'react';
import { useRouteError } from 'react-router';
import { isMissingCode, reloadForNewBuild } from '../lib/newBuild';
import { Button } from '../ui/Button';
import { Page } from '../ui/Page';

/** A screen that failed to draw, inside the shell so the rest of the app still works. */
export function ScreenError() {
  const error = useRouteError();
  const newBuild = isMissingCode(error);
  // Logged for whoever is debugging; it holds no figures, only what failed.
  console.error(error);

  useEffect(() => {
    // The screen's code changed in a deploy since this page opened: get the new build.
    if (newBuild) reloadForNewBuild();
  }, [newBuild]);

  return (
    <Page title={newBuild ? 'There’s a new version' : 'Something went wrong'}>
      <p className="muted">
        {newBuild
          ? 'Relentless was updated since this page opened. Reload to open this screen.'
          : 'This screen couldn’t be shown. Nothing you’d saved is lost.'}
      </p>
      <p>
        <Button onClick={() => window.location.reload()}>Reload</Button>
      </p>
    </Page>
  );
}
