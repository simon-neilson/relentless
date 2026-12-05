package app.relentless.calendar;

import app.relentless.common.net.PublicAddresses;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import okhttp3.Dns;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import okio.BufferedSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * The one way the server reads a calendar a person gave the link to (FR-SRC-08). The link is theirs
 * to give, so it may only reach a public address: every name is resolved here and checked, no proxy,
 * no redirects, and a capped answer. Nothing about the link or the answer is logged (FR-SRC-05).
 */
@Component
final class CalendarHttp {

    /** Why a calendar couldn't be read, as stored on the feed and shown to the person. */
    enum Failure {
        BAD_LINK,
        PRIVATE_ADDRESS,
        UNREACHABLE,
        TIMEOUT,
        NOT_FOUND,
        REFUSED,
        TOO_BIG,
        NOT_A_CALENDAR
    }

    static final class ReadException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final Failure failure;

        ReadException(Failure failure) {
            super(failure.name());
            this.failure = failure;
        }

        Failure failure() {
            return failure;
        }
    }

    private final OkHttpClient client;
    private final boolean allowLocal;
    private final long maxBytes;

    @Autowired
    CalendarHttp(CalendarFeedProperties properties, Environment environment) {
        this(properties.allowLocalAddresses(), properties.maxBytes().toBytes(), properties.timeout());
        if (properties.allowLocalAddresses()
                && Arrays.asList(environment.getActiveProfiles()).contains("prod")) {
            throw new IllegalStateException(
                    "relentless.calendar-feeds.allow-local-addresses is for tests only, and prod never allows it.");
        }
    }

    CalendarHttp(boolean allowLocal, long maxBytes, java.time.Duration timeout) {
        this.allowLocal = allowLocal;
        this.maxBytes = maxBytes;
        this.client = new OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)
                .dns(new CheckedDns(this))
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .callTimeout(timeout)
                .build();
    }

    /**
     * Checks a link the person pasted, before anything is called: {@code https://}, or {@code webcal://}
     * which calendar apps read over https.
     */
    URI check(String link) {
        URI uri;
        try {
            uri = URI.create(link.strip());
        } catch (IllegalArgumentException e) {
            throw new ReadException(Failure.BAD_LINK);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (scheme.equals("webcal") || scheme.equals("webcals")) {
            uri = URI.create("https" + uri.toString().substring(scheme.length()));
        } else if (!scheme.equals("https") && !(allowLocal && scheme.equals("http"))) {
            throw new ReadException(Failure.BAD_LINK);
        }
        if (uri.getHost() == null || uri.getHost().isBlank() || uri.getRawUserInfo() != null) {
            throw new ReadException(Failure.BAD_LINK);
        }
        checkLiteralHost(uri.getHost());
        return uri;
    }

    /** Reads the calendar at a link that has passed {@link #check}. */
    String read(URI uri) {
        Request request = new Request.Builder()
                .url(uri.toString())
                .header("Accept", "text/calendar, */*;q=0.5")
                .header("User-Agent", "Relentless calendar feed")
                .get()
                .build();
        try (Response response = client.newCall(request).execute()) {
            if (response.code() == 404 || response.code() == 410) {
                throw new ReadException(Failure.NOT_FOUND);
            }
            if (!response.isSuccessful()) {
                throw new ReadException(Failure.REFUSED);
            }
            return read(response.body());
        } catch (BlockedAddressException e) {
            throw new ReadException(Failure.PRIVATE_ADDRESS);
        } catch (InterruptedIOException e) {
            throw new ReadException(Failure.TIMEOUT);
        } catch (IOException e) {
            throw new ReadException(Failure.UNREACHABLE);
        }
    }

    private String read(ResponseBody body) throws IOException {
        if (body == null) {
            return "";
        }
        BufferedSource source = body.source();
        Buffer buffer = new Buffer();
        while (buffer.size() <= maxBytes) {
            if (source.read(buffer, 64 * 1024) == -1) {
                return buffer.readString(StandardCharsets.UTF_8);
            }
        }
        throw new ReadException(Failure.TOO_BIG);
    }

    private void checkLiteralHost(String host) {
        String bare = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        if (bare.matches("[0-9.]+") || bare.contains(":")) {
            try {
                if (!allows(InetAddress.getByName(bare))) {
                    throw new ReadException(Failure.PRIVATE_ADDRESS);
                }
            } catch (UnknownHostException e) {
                throw new ReadException(Failure.BAD_LINK);
            }
        }
    }

    boolean allows(InetAddress address) {
        return (allowLocal && address.isLoopbackAddress()) || PublicAddresses.isPublic(address);
    }

    static final class BlockedAddressException extends UnknownHostException {
        private static final long serialVersionUID = 1L;

        BlockedAddressException() {
            super("blocked");
        }
    }

    /** Resolves a name and refuses it if any address it gives is one the server may not call. */
    private record CheckedDns(CalendarHttp http) implements Dns {
        @Override
        public List<InetAddress> lookup(String hostname) throws UnknownHostException {
            List<InetAddress> all = Dns.SYSTEM.lookup(hostname);
            if (all.isEmpty() || !all.stream().allMatch(http::allows)) {
                throw new BlockedAddressException();
            }
            return all;
        }
    }
}
