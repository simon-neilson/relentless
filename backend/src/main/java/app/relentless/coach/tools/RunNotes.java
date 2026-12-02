package app.relentless.coach.tools;

import app.relentless.ai.MedicalAlert;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What tools record during one coaching run, for the output to carry. */
public final class RunNotes {

    private final List<MedicalAlert> alerts = new ArrayList<>();
    private final List<UUID> proposals = new ArrayList<>();
    private final Set<String> previews = new LinkedHashSet<>();

    public synchronized void addAlert(MedicalAlert alert) {
        alerts.add(alert);
    }

    /** A context edit or target the coach proposed (FR-CTX-06, FR-CTX-08), awaiting the user. */
    public synchronized void addProposal(UUID id) {
        proposals.add(id);
    }

    /**
     * A setting change the coach offers as a Preview button (FR-TRD-11), by its marker. Only markers
     * recorded here are kept in the text.
     */
    public synchronized void addPreview(String marker) {
        previews.add(marker);
    }

    public synchronized Set<String> previews() {
        return Set.copyOf(previews);
    }

    public synchronized List<MedicalAlert> alerts() {
        return Collections.unmodifiableList(new ArrayList<>(alerts));
    }

    public synchronized List<UUID> proposals() {
        return Collections.unmodifiableList(new ArrayList<>(proposals));
    }
}
