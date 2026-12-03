package app.relentless.ownai;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.Locale;

/**
 * Which addresses Relentless's server may call for a person's own AI (FR-OWN-07). The address is
 * theirs to give, and the server calls it, so it must never reach anything private: loopback,
 * private networks, link-local (the cloud metadata address among them), carrier-grade NAT,
 * multicast, unique-local IPv6, or the IPv6 forms that wrap an IPv4 address.
 */
final class AddressPolicy {

    private final boolean allowLocal;

    /** @param allowLocal tests only: allows plain http and this machine's own addresses */
    AddressPolicy(boolean allowLocal) {
        this.allowLocal = allowLocal;
    }

    boolean allowsLocal() {
        return allowLocal;
    }

    /**
     * Checks an address the person typed, before anything is resolved.
     *
     * @throws OwnAiException {@code BAD_ADDRESS} with a reason the person can act on
     */
    URI checkUrl(String url) {
        URI uri;
        try {
            uri = URI.create(url.strip());
        } catch (IllegalArgumentException e) {
            throw OwnAiException.badAddress("That isn't a web address.");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !(allowLocal && scheme.equals("http"))) {
            throw OwnAiException.badAddress("The address must start with https://.");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw OwnAiException.badAddress("The address needs a server name.");
        }
        if (uri.getRawUserInfo() != null) {
            throw OwnAiException.badAddress("Put a key in the key field, not in the address.");
        }
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw OwnAiException.badAddress("The address can't have a query or a # part.");
        }
        checkLiteralHost(uri);
        return uri;
    }

    /**
     * Refuses a URL whose host is an IP address the policy doesn't allow. Names are checked when
     * they're resolved; an address written as numbers is never resolved, so it's checked here.
     */
    void checkLiteralHost(URI uri) {
        String host = uri.getHost();
        if (host == null) {
            throw badHost();
        }
        String bare = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        if (bare.matches("[0-9.]+") || bare.contains(":")) {
            try {
                if (!allows(InetAddress.getByName(bare))) {
                    throw badHost();
                }
            } catch (java.net.UnknownHostException e) {
                throw badHost();
            }
        }
    }

    static OwnAiException badHost() {
        return OwnAiException.badAddress(
                "That address points to a private network. Use a public https address, for example through a tunnel.");
    }

    /** Whether a resolved address may be called. */
    boolean allows(InetAddress address) {
        if (allowLocal && address.isLoopbackAddress()) {
            return true;
        }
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
