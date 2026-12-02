import { Page } from '../../ui/Page';
import { GlassCard } from '../../ui/GlassCard';

/** Today on the web. Slice 1 is the frame; slice 3 fills it (SPEC §13, M11). */
export default function TodayPage() {
  return (
    <Page title="Today">
      <GlassCard>
        <h2>Welcome to Relentless on the web</h2>
        <p className="muted" style={{ marginTop: 8 }}>
          This is the desk: the place to read your trends, build blocks and review imports. Logging, your
          watch and the gym stay on your phone.
        </p>
      </GlassCard>
    </Page>
  );
}
