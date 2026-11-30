package app.relentless.training;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * What a coach burn estimate was made from (FR-TRN-14, SPEC §5.6), so a later session that matches
 * can reuse it, scaled by volume, instead of asking the coach again (D14).
 *
 * @param signature each exercise done and its number of sets that count, in a stable order
 * @param context a SHA-256 of the context sections the coach read
 * @param bodyweight the bodyweight that day, in kg; null if unknown
 * @param volume the session's volume in kg
 */
record BurnFingerprint(String signature, String context, BigDecimal bodyweight, BigDecimal volume) {

    /** Bodyweights this close count as the same. */
    static final BigDecimal BODYWEIGHT_TOLERANCE_KG = new BigDecimal("2.0");

    /** Volume ratios a reused estimate is scaled across; outside them, the coach is asked. */
    static final BigDecimal MIN_RATIO = new BigDecimal("0.8");

    static final BigDecimal MAX_RATIO = new BigDecimal("1.25");

    /** One exercise in a session: its library id and its sets that count. */
    record Done(UUID exerciseId, int sets) {}

    static String signature(List<Done> done) {
        Map<UUID, Integer> sets = new TreeMap<>();
        for (Done d : done) {
            if (d.sets() > 0) {
                sets.merge(d.exerciseId(), d.sets(), Integer::sum);
            }
        }
        return sets.entrySet().stream()
                .map(e -> e.getKey() + ":" + e.getValue())
                .collect(Collectors.joining(","));
    }

    static String hash(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    /** Whether an estimate made from {@code earlier} can be reused for this session. */
    boolean matches(BurnFingerprint earlier) {
        if (signature.isEmpty() || !signature.equals(earlier.signature()) || !context.equals(earlier.context())) {
            return false;
        }
        if ((bodyweight == null) != (earlier.bodyweight() == null)) {
            return false;
        }
        if (bodyweight != null
                && bodyweight.subtract(earlier.bodyweight()).abs().compareTo(BODYWEIGHT_TOLERANCE_KG) > 0) {
            return false;
        }
        BigDecimal ratio = ratio(earlier);
        return ratio != null && ratio.compareTo(MIN_RATIO) >= 0 && ratio.compareTo(MAX_RATIO) <= 0;
    }

    /** This session's volume over the earlier one's; null if either has none. */
    BigDecimal ratio(BurnFingerprint earlier) {
        if (volume == null
                || earlier.volume() == null
                || volume.signum() <= 0
                || earlier.volume().signum() <= 0) {
            return null;
        }
        return volume.divide(earlier.volume(), 6, RoundingMode.HALF_EVEN);
    }

    /** The earlier burn scaled by this session's volume. */
    int scale(int earlierKcal, BurnFingerprint earlier) {
        return BigDecimal.valueOf(earlierKcal)
                .multiply(ratio(earlier))
                .setScale(0, RoundingMode.HALF_EVEN)
                .intValueExact();
    }
}
