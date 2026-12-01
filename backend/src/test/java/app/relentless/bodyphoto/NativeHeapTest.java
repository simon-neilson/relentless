package app.relentless.bodyphoto;

import static org.assertj.core.api.Assertions.assertThatCode;

import org.junit.jupiter.api.Test;

class NativeHeapTest {

    @Test
    void trimmingIsSafeOnAnyPlatform() {
        // glibc trims; elsewhere (a Mac) it does nothing. Either way it never throws.
        assertThatCode(NativeHeap::trim).doesNotThrowAnyException();
        assertThatCode(NativeHeap::trim).doesNotThrowAnyException();
    }
}
