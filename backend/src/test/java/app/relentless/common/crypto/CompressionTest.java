package app.relentless.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class CompressionTest {

    @Test
    void aLongRepetitiveValueShrinksAndComesBackAsItWas() {
        byte[] raw = "{\"role\":\"user\",\"content\":[{\"type\":\"tool_result\",\"content\":\"kcal 1840\"}]},"
                .repeat(200)
                .getBytes(StandardCharsets.UTF_8);

        byte[] packed = Compression.shrink(raw);

        assertThat(packed).isNotNull();
        assertThat(packed.length).isLessThan(raw.length / 3);
        assertThat(Compression.expand(packed)).isEqualTo(raw);
    }

    @Test
    void aShortValueIsLeftAlone() {
        assertThat(Compression.shrink("72".getBytes(StandardCharsets.UTF_8))).isNull();
        assertThat(Compression.shrink(new byte[Compression.FROM - 1])).isNull();
    }

    @Test
    void aValueThatWontShrinkIsLeftAlone() {
        byte[] random = new byte[4096];
        new SecureRandom().nextBytes(random);

        assertThat(Compression.shrink(random)).isNull();
    }

    @Test
    void aDamagedValueIsRefused() {
        byte[] packed = Compression.shrink("abc".repeat(1000).getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> Compression.expand(Arrays.copyOf(packed, packed.length / 2)))
                .isInstanceOf(IllegalStateException.class);
    }
}
