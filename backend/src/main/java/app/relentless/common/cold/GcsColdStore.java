package app.relentless.common.cold;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A Cloud Storage bucket, through its JSON API, signed in as the Cloud Run service's own account
 * from the metadata server, so it needs no key and no client library. The bucket is made by {@code
 * infra/gcp-bootstrap.sh}; until it's there, {@link #ready()} says no and nothing moves. Never logs
 * what an object holds.
 */
class GcsColdStore implements ColdStore {

    private static final Logger log = LoggerFactory.getLogger(GcsColdStore.class);
    private static final String API = "https://storage.googleapis.com/storage/v1/b/";
    private static final String UPLOAD = "https://storage.googleapis.com/upload/storage/v1/b/";
    private static final URI TOKEN =
            URI.create("http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token");
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final String bucket;
    private final Clock clock;
    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private volatile String token;
    private volatile Instant tokenUntil = Instant.EPOCH;
    private volatile Boolean ready;

    GcsColdStore(String bucket, Clock clock) {
        this.bucket = bucket;
        this.clock = clock;
    }

    @Override
    public boolean ready() {
        Boolean known = ready;
        if (known == null) {
            try {
                known = send(
                                        HttpRequest.newBuilder(URI.create(API + encode(bucket) + "?fields=name"))
                                                .GET(),
                                        HttpResponse.BodyHandlers.discarding())
                                .statusCode()
                        == 200;
            } catch (RuntimeException e) {
                known = false;
            }
            if (!known) {
                log.warn("The cold storage bucket isn't there yet, so nothing moves to it");
            }
            ready = known;
        }
        return known;
    }

    @Override
    public void put(String name, byte[] bytes) {
        HttpResponse<String> response = send(
                HttpRequest.newBuilder(URI.create(UPLOAD + encode(bucket) + "/o?uploadType=media&ifGenerationMatch=0"
                                + "&name=" + encode(name)))
                        .header("Content-Type", "application/octet-stream")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(bytes)),
                HttpResponse.BodyHandlers.ofString());
        check(response.statusCode(), 200, "store");
    }

    @Override
    public byte[] read(String name, long offset, int length) {
        HttpResponse<byte[]> response = send(
                HttpRequest.newBuilder(URI.create(object(name) + "?alt=media"))
                        .header("Range", "bytes=" + offset + "-" + (offset + length - 1))
                        .GET(),
                HttpResponse.BodyHandlers.ofByteArray());
        check(response.statusCode(), 206, "read");
        if (response.body().length != length) {
            throw new IllegalStateException(
                    "Cold storage returned " + response.body().length + " bytes, not " + length);
        }
        return response.body();
    }

    @Override
    public void delete(String name) {
        int status = send(
                        HttpRequest.newBuilder(URI.create(object(name))).DELETE(),
                        HttpResponse.BodyHandlers.discarding())
                .statusCode();
        if (status != 404) {
            check(status, 204, "delete");
        }
    }

    @Override
    public List<String> list(String prefix) {
        List<String> names = new ArrayList<>();
        String page = null;
        do {
            String uri = API + encode(bucket) + "/o?fields=items(name),nextPageToken&prefix=" + encode(prefix)
                    + (page == null ? "" : "&pageToken=" + encode(page));
            HttpResponse<String> response =
                    send(HttpRequest.newBuilder(URI.create(uri)).GET(), HttpResponse.BodyHandlers.ofString());
            check(response.statusCode(), 200, "list");
            JsonNode body = json.readTree(response.body());
            for (JsonNode item : body.path("items")) {
                names.add(item.path("name").asString());
            }
            page = body.path("nextPageToken").asString(null);
        } while (page != null);
        return names;
    }

    private String object(String name) {
        return API + encode(bucket) + "/o/" + encode(name);
    }

    /** Sends a request with the service's token, once more after a moment if Cloud Storage is busy. */
    private <T> HttpResponse<T> send(HttpRequest.Builder request, HttpResponse.BodyHandler<T> body) {
        try {
            HttpResponse<T> response = http.send(
                    request.copy()
                            .timeout(TIMEOUT)
                            .header("Authorization", "Bearer " + token())
                            .build(),
                    body);
            if (response.statusCode() == 429 || response.statusCode() >= 500) {
                Thread.sleep(1000);
                response = http.send(
                        request.timeout(TIMEOUT)
                                .header("Authorization", "Bearer " + token())
                                .build(),
                        body);
            }
            return response;
        } catch (IOException e) {
            throw new IllegalStateException("Cold storage can't be reached", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted reaching cold storage", e);
        }
    }

    private String token() throws IOException, InterruptedException {
        if (token == null || clock.instant().isAfter(tokenUntil)) {
            HttpResponse<String> response = http.send(
                    HttpRequest.newBuilder(TOKEN)
                            .timeout(TIMEOUT)
                            .header("Metadata-Flavor", "Google")
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            check(response.statusCode(), 200, "sign in to");
            JsonNode body = json.readTree(response.body());
            token = body.path("access_token").asString();
            // Renewed a minute before it runs out.
            tokenUntil = clock.instant()
                    .plusSeconds(Math.max(0, body.path("expires_in").asLong() - 60));
        }
        return token;
    }

    private static void check(int status, int expected, String what) {
        if (status != expected) {
            throw new IllegalStateException("Couldn't " + what + " cold storage: HTTP " + status);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
