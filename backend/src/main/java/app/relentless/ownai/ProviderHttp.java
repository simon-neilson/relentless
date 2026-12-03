package app.relentless.ownai;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import okhttp3.Dns;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import okio.BufferedSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The one way Relentless's server calls a person's own AI (FR-OWN-07). Every name is resolved
 * here and every address checked against {@link AddressPolicy}; the connection then goes to the
 * address that was checked, so a name can't be re-pointed in between. No proxy, no redirects, and
 * answers capped in size. Nothing about a request or its answer is logged but the provider, the
 * status and the time it took: never a key, an address or a body (§9.3).
 */
@Component
final class ProviderHttp {

    private static final Logger log = LoggerFactory.getLogger(ProviderHttp.class);
    private static final MediaType JSON = MediaType.get("application/json");
    private static final int MAX_ATTEMPTS = 3;

    private final OkHttpClient client;
    private final AddressPolicy policy;
    private final long maxBytes;

    @org.springframework.beans.factory.annotation.Autowired
    ProviderHttp(OwnAiProperties properties, org.springframework.core.env.Environment environment) {
        this(
                new AddressPolicy(properties.allowLocalAddresses()),
                properties.maxResponse().toBytes());
        if (properties.allowLocalAddresses()
                && java.util.Arrays.asList(environment.getActiveProfiles()).contains("prod")) {
            throw new IllegalStateException(
                    "relentless.own-ai.allow-local-addresses is for tests only, and prod never allows it. Remove it.");
        }
    }

    ProviderHttp(AddressPolicy policy, long maxBytes) {
        this.policy = policy;
        this.maxBytes = maxBytes;
        this.client = new OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)
                .dns(new CheckedDns(policy))
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .build();
    }

    AddressPolicy policy() {
        return policy;
    }

    /** An answer: its status and body, read in full up to the cap. */
    record Answer(int status, byte[] body) {
        boolean ok() {
            return status >= 200 && status < 300;
        }
    }

    /**
     * Posts JSON, retrying a rate limit or a server error with backoff while time allows (§6.6).
     *
     * @param provider for the log and the person's messages
     */
    Answer postJson(String provider, URI url, Map<String, String> headers, byte[] body, Duration timeout) {
        Request.Builder request = new Request.Builder().url(url.toString()).post(RequestBody.create(body, JSON));
        headers.forEach(request::header);
        return send(provider, request.build(), timeout);
    }

    Answer get(String provider, URI url, Map<String, String> headers, Duration timeout) {
        Request.Builder request = new Request.Builder().url(url.toString()).get();
        headers.forEach(request::header);
        return send(provider, request.build(), timeout);
    }

    private Answer send(String provider, Request request, Duration timeout) {
        policy.checkLiteralHost(request.url().uri());
        Instant deadline = Instant.now().plus(timeout);
        Answer answer = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            Duration left = Duration.between(Instant.now(), deadline);
            if (left.isNegative() || left.isZero()) {
                throw new OwnAiException(OwnAiException.Reason.TIMEOUT, provider + " didn't answer in time.");
            }
            Instant started = Instant.now();
            answer = once(provider, request, left);
            log.info(
                    "Own AI call to {} answered {} in {} ms",
                    provider,
                    answer.status(),
                    Duration.between(started, Instant.now()).toMillis());
            boolean retry = answer.status() == 429 || answer.status() >= 500;
            if (!retry || attempt == MAX_ATTEMPTS) {
                return answer;
            }
            Duration wait = Duration.ofMillis(500L << (attempt - 1));
            if (Instant.now().plus(wait).isAfter(deadline)) {
                return answer;
            }
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new OwnAiException(OwnAiException.Reason.UNAVAILABLE, provider + " couldn't be reached.");
            }
        }
        return answer;
    }

    private Answer once(String provider, Request request, Duration timeout) {
        OkHttpClient timed = client.newBuilder().callTimeout(timeout).build();
        try (Response response = timed.newCall(request).execute()) {
            return new Answer(response.code(), read(provider, response.body()));
        } catch (BlockedAddressException e) {
            throw AddressPolicy.badHost();
        } catch (InterruptedIOException e) {
            throw new OwnAiException(OwnAiException.Reason.TIMEOUT, provider + " didn't answer in time.");
        } catch (UnknownHostException e) {
            throw new OwnAiException(OwnAiException.Reason.UNAVAILABLE, "That server's name couldn't be found.");
        } catch (IOException e) {
            throw new OwnAiException(OwnAiException.Reason.UNAVAILABLE, provider + " couldn't be reached.");
        }
    }

    private byte[] read(String provider, ResponseBody body) throws IOException {
        if (body == null) {
            return new byte[0];
        }
        BufferedSource source = body.source();
        Buffer buffer = new Buffer();
        while (buffer.size() <= maxBytes) {
            long read = source.read(buffer, 64 * 1024);
            if (read == -1) {
                return buffer.readByteArray();
            }
        }
        throw new OwnAiException(OwnAiException.Reason.BAD_ANSWER, provider + "'s answer was too long.");
    }

    /** A name resolved only to addresses the policy refuses. */
    static final class BlockedAddressException extends UnknownHostException {
        private static final long serialVersionUID = 1L;

        BlockedAddressException() {
            super("blocked");
        }
    }

    /** Resolves a name and keeps only the addresses the policy allows; none means the call fails. */
    private record CheckedDns(AddressPolicy policy) implements Dns {
        @Override
        public List<InetAddress> lookup(String hostname) throws UnknownHostException {
            List<InetAddress> all = Dns.SYSTEM.lookup(hostname);
            // Any refused address refuses the name: a name that mixes public and private addresses
            // is someone trying their luck.
            if (all.isEmpty() || !all.stream().allMatch(policy::allows)) {
                throw new BlockedAddressException();
            }
            return all;
        }
    }
}
