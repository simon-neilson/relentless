package app.relentless.training;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * What a coach burn estimate was made from (FR-TRN-14, SPEC §5.6), so a later session that matches
 * can reuse it, scaled by volume, instead of asking the coach again (D14).
 *
 * @param signature each exercise done with at least one set that counts, in a stable order. The
 *     number of sets isn't part of it: a session with more or fewer sets of the same exercises is
 *     similar, and the volume scales the burn up or down
 * @param context a SHA-256 of the context sections the coach read
 * @param bodyweight the bodyweight that day, in kg; null if unknown
 * @param volume the session's volume in kg
 */
record BurnFingerprint(String signature, String context, BigDecimal bodyweight, BigDecimal volume) {

    /** Bodyweights this close count as the same. */
    static final BigDecimal BODYWEIGHT_TOLERANCE_KG = new BigDecimal("2.0");

    /** Volume ratios a reused estimate is scaled across; outside them, the coach is asked. */
    static final BigDecimal MIN_RATIO = new BigDecimal("0.67");

    static final BigDecimal MAX_RATIO = new BigDecimal("1.5");

    /** One exercise in a session: its library id and its sets that count. */
    record Done(UUID exerciseId, int sets) {}

    static String signature(List<Done> done) {
        Set<UUID> exercises = new TreeSet<>();
        for (Done d : done) {
            if (d.sets() > 0) {
                exercises.add(d.exerciseId());
            }
        }
        return exercises.stream().map(UUID::toString).collect(Collectors.joining(","));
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

    /** Whether this is what {@code earlier} was made from: the same exercises, context, bodyweight and volume. */
    boolean sameAs(BurnFingerprint earlier) {
        return earlier != null
                && signature.equals(earlier.signature())
                && context.equals(earlier.context())
                && same(bodyweight, earlier.bodyweight())
                && same(volume, earlier.volume());
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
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
