package app.relentless.web;

import java.nio.file.Path;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where the built web app is (SPEC §8.8, D36). The image sets it to {@code /app/web}; when it's
 * unset, as in local runs and most tests, the API serves no web page.
 *
 * @param dir the folder holding {@code index.html} and {@code assets/}, built from {@code web/}
 */
@ConfigurationProperties("relentless.web")
public record WebAppProperties(@Nullable Path dir) {

    /** Whether there's a built web app to serve. */
    public boolean enabled() {
        return dir != null;
    }
}
