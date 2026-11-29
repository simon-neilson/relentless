package app.relentless.coach.prompt;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;

/** A versioned Markdown resource: its first line is {@code <!-- name: N -->}, which is stripped. */
record VersionedText(int version, String text) {

    static VersionedText read(String resource, String versionName) {
        String raw;
        try (InputStream in = new ClassPathResource(resource).getInputStream()) {
            raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + resource, e);
        }
        Matcher header = Pattern.compile("\\A<!--\\s*" + Pattern.quote(versionName) + ":\\s*(\\d+)\\s*-->\\R")
                .matcher(raw);
        if (!header.find()) {
            throw new IllegalStateException(resource + " must start with <!-- " + versionName + ": N -->");
        }
        return new VersionedText(
                Integer.parseInt(header.group(1)), raw.substring(header.end()).strip());
    }

    static String plain(String resource) {
        try (InputStream in = new ClassPathResource(resource).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + resource, e);
        }
    }
}
