import { useRouteError } from 'react-router';
import { Button } from '../ui/Button';
import { Page } from '../ui/Page';

/** A screen that failed to draw, inside the shell so the rest of the app still works. */
export function ScreenError() {
  const error = useRouteError();
  // Logged for whoever is debugging; it holds no figures, only what failed.
  console.error(error);
  return (
    <Page title="Something went wrong">
      <p className="muted">This screen couldn’t be shown. Nothing you’d saved is lost.</p>
      <p>
        <Button onClick={() => window.location.reload()}>Reload</Button>
      </p>
    </Page>
  );
}
