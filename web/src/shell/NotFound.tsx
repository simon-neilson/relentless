import { Link } from 'react-router';
import { Page } from '../ui/Page';

export function NotFound() {
  return (
    <Page title="Not here">
      <p className="muted">
        There&apos;s nothing at this address. <Link to="/">Back to Today</Link>
      </p>
    </Page>
  );
}
