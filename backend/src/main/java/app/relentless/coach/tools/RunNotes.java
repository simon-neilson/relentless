package app.relentless.coach.tools;

import app.relentless.ai.MedicalAlert;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** What tools record during one coaching run, for the output to carry. */
public final class RunNotes {

    private final List<MedicalAlert> alerts = new ArrayList<>();
    private final List<UUID> proposals = new ArrayList<>();

    public synchronized void addAlert(MedicalAlert alert) {
        alerts.add(alert);
    }

    /** A context edit or target the coach proposed (FR-CTX-06, FR-CTX-08), awaiting the user. */
    public synchronized void addProposal(UUID id) {
        proposals.add(id);
    }

    public synchronized List<MedicalAlert> alerts() {
        return Collections.unmodifiableList(new ArrayList<>(alerts));
    }

    public synchronized List<UUID> proposals() {
        return Collections.unmodifiableList(new ArrayList<>(proposals));
    }
}
