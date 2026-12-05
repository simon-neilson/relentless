package app.relentless.stats.source;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.engine.ProvenanceMix;
import java.time.LocalDate;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import org.junit.jupiter.api.Test;

/** A day's figures read back from their text exactly as they were, or not at all. */
class DaySummaryCodecTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 2);
    private static final String BASIS = "0123456789abcdef";

    @Property(tries = 500)
    void everyDayReadsBackTheSame(@ForAll long seed) {
        DayContent day = day(new Random(seed));

        String text = DaySummaryCodec.write(DAY, BASIS, day);

        assertThat(DaySummaryCodec.read(text, DAY, BASIS)).contains(day);
    }

    @Test
    void anEmptyDayAndAnOddOneReadBackTheSame() {
        DayContent odd = new DayContent(
                1,
                new NutritionTotals(-0.0, 0.1 + 0.2, 1e-9, 123456789.125, null, 0.0, 3.0),
                new ProvenanceMix(0, 0, 1e300),
                -0.0,
                Double.MIN_VALUE,
                ProvenanceMix.NONE,
                9007199254740993.0,
                0.0,
                true,
                null,
                new Movement(null, null, null, null, null, null));

        for (DayContent day : new DayContent[] {DayContent.EMPTY, odd}) {
            assertThat(DaySummaryCodec.read(DaySummaryCodec.write(DAY, BASIS, day), DAY, BASIS))
                    .contains(day);
        }
    }

    @Test
    void textForAnotherDayOrBasisIsNotRead() {
        String text = DaySummaryCodec.write(DAY, BASIS, DayContent.EMPTY);

        assertThat(DaySummaryCodec.read(text, DAY.plusDays(1), BASIS)).isEmpty();
        assertThat(DaySummaryCodec.read(text, DAY, "fedcba9876543210")).isEmpty();
        assertThat(DaySummaryCodec.read("[1,2]", DAY, BASIS)).isEmpty();
        assertThat(DaySummaryCodec.read("not json", DAY, BASIS)).isEmpty();
    }

    @Test
    void aDayIsSmall() {
        Map<String, Sessions.Tally> byType = new TreeMap<>();
        byType.put("strength", Sessions.Tally.NONE.plus(70.0, null));
        DayContent day = new DayContent(
                6,
                new NutritionTotals(
                        2735.2, 161.9, 287.0, 92.9, null, null, null, new NutritionTotals.Meals(true, true, true)),
                new ProvenanceMix(2735.2, 0, 0),
                332.0,
                481.0,
                new ProvenanceMix(813, 0, 0),
                9349.0,
                332.0,
                false,
                9349.0,
                new Movement(7.012, 7.0, null, 332.0, new Sessions(70, byType), 332.0));

        assertThat(DaySummaryCodec.write(DAY, BASIS, day)).hasSizeLessThan(220);
    }

    private static DayContent day(Random r) {
        return new DayContent(
                r.nextInt(40),
                r.nextBoolean()
                        ? null
                        : new NutritionTotals(
                                number(r),
                                number(r),
                                number(r),
                                number(r),
                                number(r),
                                number(r),
                                number(r),
                                new NutritionTotals.Meals(r.nextBoolean(), r.nextBoolean(), r.nextBoolean())),
                mix(r),
                number(r),
                number(r),
                mix(r),
                number(r),
                amount(r),
                r.nextBoolean(),
                number(r),
                r.nextInt(4) == 0
                        ? Movement.NONE
                        : new Movement(number(r), number(r), number(r), number(r), sessions(r), number(r)));
    }

    private static Sessions sessions(Random r) {
        if (r.nextBoolean()) {
            return null;
        }
        Map<String, Sessions.Tally> byType = new TreeMap<>();
        for (int i = r.nextInt(4); i > 0; i--) {
            Sessions.Tally tally = Sessions.Tally.NONE;
            for (int s = 1 + r.nextInt(3); s > 0; s--) {
                tally = tally.plus(number(r), number(r));
            }
            byType.put("type-" + r.nextInt(1000), tally);
        }
        return new Sessions(amount(r), byType);
    }

    private static ProvenanceMix mix(Random r) {
        return new ProvenanceMix(amount(r), amount(r), amount(r));
    }

    private static Double number(Random r) {
        return r.nextInt(5) == 0 ? null : amount(r);
    }

    /** Whole numbers, decimals as sums of them come out, and the odd extreme. */
    private static double amount(Random r) {
        return switch (r.nextInt(6)) {
            case 0 -> r.nextInt(20000);
            case 1 -> Math.round(r.nextDouble() * 50000) / 10.0;
            case 2 -> 0.1 * r.nextInt(100) + 0.2 * r.nextInt(100);
            case 3 -> r.nextDouble() * 1e6;
            case 4 -> 0.0;
            default -> {
                double any = Math.abs(Double.longBitsToDouble(r.nextLong()) % 1e12);
                yield Double.isFinite(any) ? any : 0.5;
            }
        };
    }
}
