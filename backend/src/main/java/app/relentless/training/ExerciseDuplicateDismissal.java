package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Collection;
import java.util.UUID;
import java.util.stream.Collectors;

/** Likely duplicates someone said are not the same, so they aren't pointed out again (FR-TRN-02). */
@Entity
@Table(name = "exercise_duplicate_dismissal")
class ExerciseDuplicateDismissal extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String groupKey;

    protected ExerciseDuplicateDismissal() {}

    ExerciseDuplicateDismissal(UUID userId, String groupKey) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.groupKey = groupKey;
    }

    String getGroupKey() {
        return groupKey;
    }

    /** The exercise ids, sorted and joined: the same group always gives the same key. */
    static String keyOf(Collection<UUID> exerciseIds) {
        return exerciseIds.stream().map(UUID::toString).sorted().distinct().collect(Collectors.joining(","));
    }
}
