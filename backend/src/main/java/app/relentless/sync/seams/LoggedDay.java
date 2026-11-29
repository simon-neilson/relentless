package app.relentless.sync.seams;

import org.jspecify.annotations.Nullable;

/**
 * What was logged by hand (chat, form, photo, import) on one day, for the overlap rules: device
 * entries left out.
 *
 * @param steps steps logged by hand, or null if none were
 * @param activeKcal active calories of activities logged by hand, or null if none were
 */
public record LoggedDay(@Nullable Integer steps, @Nullable Double activeKcal) {

    public static final LoggedDay NOTHING = new LoggedDay(null, null);
}
