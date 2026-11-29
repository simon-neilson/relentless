package app.relentless.sync.seams;

import org.jspecify.annotations.Nullable;

/**
 * Where a device value came from (FR-DEV-05). Device entries are always {@code precise}, with
 * source {@code health_connect}.
 *
 * @param dataOrigin the app that wrote it, such as {@code com.sec.android.app.shealth}, where
 *     reported; for a daily total, every app that contributed, comma-separated
 * @param device the device, such as {@code Galaxy Watch7}, where reported
 */
public record DeviceProvenance(
        @Nullable String dataOrigin, @Nullable String device) {

    public static final String SOURCE = "health_connect";
    public static final String PROVENANCE = "precise";
}
