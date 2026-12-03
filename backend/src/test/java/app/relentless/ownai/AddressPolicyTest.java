package app.relentless.ownai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.net.URI;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Self-hosted addresses can't reach anything private (FR-OWN-07). */
class AddressPolicyTest {

    private final AddressPolicy policy = new AddressPolicy(false);

    @ParameterizedTest
    @ValueSource(
            strings = {
                "127.0.0.1",
                "10.1.2.3",
                "172.16.0.1",
                "172.31.255.255",
                "192.168.1.1",
                "169.254.169.254",
                "100.64.0.1",
                "100.127.255.255",
                "0.0.0.0",
                "224.0.0.1",
                "255.255.255.255",
                "198.18.0.1",
                "192.0.0.170",
                "::1",
                "::",
                "fe80::1",
                "fd00::1",
                "fc12::1",
                "::ffff:127.0.0.1",
                "::ffff:169.254.169.254",
                "::127.0.0.1",
                "64:ff9b::a9fe:a9fe",
                "2002:a9fe:a9fe::1",
                "2001:0:4136:e378::1",
                "ff02::1"
            })
    void privateAddressesAreRefused(String address) throws Exception {
        assertThat(policy.allows(InetAddress.getByName(address))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"8.8.8.8", "1.1.1.1", "100.128.0.1", "172.32.0.1", "2606:4700:4700::1111"})
    void publicAddressesAreAllowed(String address) throws Exception {
        assertThat(policy.allows(InetAddress.getByName(address))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://models.example.com/v1",
                "ftp://models.example.com/v1",
                "https://user:pass@models.example.com/v1",
                "https://models.example.com/v1?x=1",
                "https://127.0.0.1/v1",
                "https://[::1]/v1",
                "https://169.254.169.254/latest",
                "https:///v1",
                "not a url"
            })
    void badUrlsAreRefusedWithAReason(String url) {
        assertThatThrownBy(() -> policy.checkUrl(url))
                .isInstanceOf(OwnAiException.class)
                .satisfies(e -> assertThat(((OwnAiException) e).reason()).isEqualTo(OwnAiException.Reason.BAD_ADDRESS))
                .hasMessageNotContaining(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://models.example.com/v1", "https://8.8.8.8:8443/v1"})
    void publicHttpsUrlsAreAccepted(String url) {
        assertThat(policy.checkUrl(url)).isEqualTo(URI.create(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://127.0.0.1:8080/v1", "http://localhost:8080/v1"})
    void testsMayUseThisMachineOverHttp(String url) {
        assertThat(new AddressPolicy(true).checkUrl(url)).isEqualTo(URI.create(url));
    }
}
