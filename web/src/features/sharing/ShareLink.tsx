import { Navigate, useParams } from 'react-router';

/** A manager's code as a link (FR-SHR-02): opens Sharing with the code filled in. */
export function ShareLink() {
  const { code = '' } = useParams();
  return <Navigate to={`/you/settings?shareCode=${encodeURIComponent(code)}#sharing`} replace />;
}
