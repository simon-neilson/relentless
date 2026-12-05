package app.relentless.sync;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A day of heart-rate samples as one value (D68): {@code p1|}, the first sample's time in epoch
 * milliseconds and its reading, then each later sample as milliseconds since the one before and its
 * reading: {@code p1|1796342400000:72,60000:73,59500:71}. Times keep their milliseconds, so a sample
 * comes back exactly as it was sent. Sealing compresses it ({@code FieldCipher}).
 */
final class HrPack {

    private static final String FORMAT = "p1|";

    private HrPack() {}

    /** Samples sorted by time, one per instant. */
    static String pack(List<HrSamples.Sample> sorted) {
        StringBuilder out = new StringBuilder(FORMAT.length() + sorted.size() * 9);
        out.append(FORMAT);
        long previous = 0;
        for (int i = 0; i < sorted.size(); i++) {
            HrSamples.Sample sample = sorted.get(i);
            long at = sample.at().toEpochMilli();
            if (i > 0) {
                out.append(',');
            }
            out.append(i == 0 ? at : at - previous).append(':').append(sample.bpm());
            previous = at;
        }
        return out.toString();
    }

    static List<HrSamples.Sample> unpack(String packed) {
        if (!packed.startsWith(FORMAT)) {
            throw new IllegalArgumentException("Not a day of heart-rate samples");
        }
        String body = packed.substring(FORMAT.length());
        List<HrSamples.Sample> samples = new ArrayList<>();
        if (body.isEmpty()) {
            return samples;
        }
        long at = 0;
        boolean first = true;
        for (String part : body.split(",")) {
            int colon = part.indexOf(':');
            long time = Long.parseLong(part.substring(0, colon));
            at = first ? time : at + time;
            first = false;
            samples.add(new HrSamples.Sample(Instant.ofEpochMilli(at), Integer.parseInt(part.substring(colon + 1))));
        }
        return samples;
    }
}
