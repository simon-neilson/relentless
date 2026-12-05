package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class HrPackTest {

    @Test
    void aDayOfSamplesComesBackExactlyAsItWas() {
        Instant start = Instant.parse("2026-12-04T00:00:00.250Z");
        List<HrSamples.Sample> samples = List.of(
                new HrSamples.Sample(start, 58),
                new HrSamples.Sample(start.plusMillis(60_000), 61),
                new HrSamples.Sample(start.plusMillis(119_500), 140),
                new HrSamples.Sample(start.plusSeconds(86_000), 55));

        String packed = HrPack.pack(samples);

        assertThat(packed).isEqualTo("p1|1796342400250:58,60000:61,59500:140,85880500:55");
        assertThat(HrPack.unpack(packed)).isEqualTo(samples);
    }

    @Test
    void aSampleCostsAFewCharactersBeforeCompression() {
        Instant start = Instant.parse("2026-12-04T00:00:00Z");
        List<HrSamples.Sample> day = java.util.stream.IntStream.range(0, 1440)
                .mapToObj(i -> new HrSamples.Sample(start.plusSeconds(60L * i), 60 + i % 40))
                .toList();

        assertThat(HrPack.pack(day).length()).isLessThan(1440 * 10);
        assertThat(HrPack.unpack(HrPack.pack(day))).isEqualTo(day);
    }
}
