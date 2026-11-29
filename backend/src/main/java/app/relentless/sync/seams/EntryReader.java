package app.relentless.sync.seams;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;

/** Reads entries for the overlap rules (M4 owns entries). Called inside a transaction bound to the user. */
public interface EntryReader {

    /** Measurements of a type logged by hand (not from a device) between two times, not deleted. */
    List<LoggedMeasurement> loggedMeasurements(UUID userId, String measurementType, Instant from, Instant to);

    /** The latest device reading of a measurement type at or before a time, such as the BMR in force. */
    OptionalDouble latestDeviceValue(UUID userId, String measurementType, Instant atOrBefore);

    /** What was logged by hand that day. */
    LoggedDay loggedDay(UUID userId, LocalDate date);

    /** The day's device activity entry, if there is one. */
    Optional<DeviceDay> deviceDay(UUID userId, LocalDate date);
}
