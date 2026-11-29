package app.relentless.sync.seams;

/** Device data that becomes an entry: a day's totals, an exercise session or a measurement. */
public sealed interface DeviceEntry permits DeviceDay, DeviceExercise, DeviceMeasurement {

    DeviceProvenance provenance();

    default EntryKind kind() {
        return this instanceof DeviceMeasurement ? EntryKind.MEASUREMENT : EntryKind.ACTIVITY;
    }
}
