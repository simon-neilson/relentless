package app.relentless.web;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Serves the web app from the API's own address (SPEC §8.8, D36, ADR 0007).
 *
 * <p>Built files under {@code /assets} carry a content hash in their names, so browsers keep them
 * for a year. Every other address that isn't a file is one of the web app's own pages, such as
 * {@code /trends/weight}, and gets {@code index.html}, which browsers check on every load so a
 * deploy shows at once. The API's own paths never fall back to the page: an unknown one is a 404.
 *
 * <p>The web app holds no health data, only code, so these files are cacheable; the API's
 * responses stay {@code no-store} (FR-WEB-11).
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class WebAppConfig implements WebMvcConfigurer {

    /** Paths that belong to the API, its docs or its health check, never to the web app. */
    static final List<String> SERVER_PATHS = List.of("api", "actuator", "v3", "swagger-ui", "error");

    private static final Duration HASHED_ASSET_LIFETIME = Duration.ofDays(365);

    private final WebAppProperties properties;

    WebAppConfig(WebAppProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path dir = properties.dir();
        if (dir == null) {
            return;
        }
        String root = dir.toUri().toString();
        String location = root.endsWith("/") ? root : root + "/";
        registry.addResourceHandler("/assets/**")
                .addResourceLocations(location + "assets/")
                .setCacheControl(
                        CacheControl.maxAge(HASHED_ASSET_LIFETIME).cachePublic().immutable());
        registry.addResourceHandler("/**")
                .addResourceLocations(location)
                .setCacheControl(CacheControl.noCache())
                .resourceChain(false)
                .addResolver(new PageFallbackResolver());
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        // The resource handler ignores an empty path, so the root forwards to the page by name.
        if (properties.enabled()) {
            registry.addViewController("/").setViewName("forward:/index.html");
        }
    }

    /** A file if there is one, otherwise {@code index.html} for any path that isn't the API's. */
    static final class PageFallbackResolver extends PathResourceResolver {

        @Override
        protected @Nullable Resource getResource(String resourcePath, Resource location) throws IOException {
            if (isServerPath(resourcePath) || resourcePath.startsWith("assets/")) {
                return null;
            }
            Resource file = super.getResource(resourcePath, location);
            return file != null ? file : super.getResource("index.html", location);
        }

        static boolean isServerPath(String resourcePath) {
            String first = resourcePath.split("/", 2)[0];
            return SERVER_PATHS.stream().anyMatch(prefix -> first.equals(prefix) || first.startsWith(prefix + "."));
        }
    }
}
