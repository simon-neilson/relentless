package app.relentless.common.net;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;

/**
 * Whether an address is on the public internet, for the server's calls to an address a person gave
 * (FR-OWN-07, FR-SRC-08). Refuses loopback, private networks, link-local (the cloud metadata address
 * among them), carrier-grade NAT, multicast, unique-local IPv6, and the IPv6 forms that wrap an IPv4
 * address.
 */
public final class PublicAddresses {

    private PublicAddresses() {}

    public static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }
        byte[] b = address.getAddress();
        if (address instanceof Inet4Address) {
            return publicV4(b);
        }
        if (address instanceof Inet6Address) {
            int first = b[0] & 0xff;
            // fc00::/7 unique local
            if ((first & 0xfe) == 0xfc) {
                return false;
            }
            // 2002::/16 6to4 and 2001::/32 Teredo wrap IPv4 addresses
            if (first == 0x20 && ((b[1] & 0xff) == 0x02 || ((b[1] & 0xff) == 0x01 && b[2] == 0 && b[3] == 0))) {
                return false;
            }
            // 64:ff9b::/96 NAT64, and ::/96 IPv4-compatible
            boolean zeroTo11 = true;
            for (int i = 0; i < 12; i++) {
                zeroTo11 &= b[i] == 0;
            }
            boolean nat64 =
                    (b[0] & 0xff) == 0x00 && (b[1] & 0xff) == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b;
            return !zeroTo11 && !nat64;
        }
        return false;
    }

    private static boolean publicV4(byte[] b) {
        int a = b[0] & 0xff;
        int c = b[1] & 0xff;
        return !(a == 0
                || a == 10
                || a == 127
                || (a == 100 && c >= 64 && c <= 127) // carrier-grade NAT
                || (a == 169 && c == 254)
                || (a == 172 && c >= 16 && c <= 31)
                || (a == 192 && c == 168)
                || (a == 192 && c == 0 && (b[2] & 0xff) == 0) // IETF protocol assignments
                || (a == 198 && (c == 18 || c == 19)) // benchmarking
                || a >= 224); // multicast, reserved and broadcast
    }
}
