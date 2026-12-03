package app.relentless.ownai;

import app.relentless.common.net.PublicAddresses;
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
        return PublicAddresses.isPublic(address);
    }
}
