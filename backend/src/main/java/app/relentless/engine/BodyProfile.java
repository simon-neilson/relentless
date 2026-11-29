package app.relentless.engine;

import app.relentless.user.Sex;
import java.time.LocalDate;

/**
 * The profile facts the starting estimate needs (FR-ACC-04). Any of them may be missing, in which case
 * there's no Mifflin–St Jeor estimate.
 */
public record BodyProfile(LocalDate dateOfBirth, Sex sex, Double heightCm) {

    public static final BodyProfile UNKNOWN = new BodyProfile(null, null, null);
}
