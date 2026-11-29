package app.relentless.common.db;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.StringJoiner;

/**
 * A libpq-style connection URI ({@code postgres://user:password@host:port/db?sslmode=require}),
 * as Neon and the Secret Manager secrets provide it, converted to what JDBC needs.
 *
 * <p>Error messages never include the URI, because it contains the password.
 */
public record PostgresUri(String jdbcUrl, String username, String password) {

    /** libpq query parameters whose pgjdbc names differ. Others pass through unchanged. */
    private static final Map<String, String> JDBC_PARAMETER_NAMES = Map.of(
            "channel_binding", "channelBinding",
            "application_name", "ApplicationName",
            "connect_timeout", "connectTimeout");

    public static PostgresUri parse(String value) {
        URI uri;
        try {
            uri = new URI(value.strip());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Database URL is not a valid URI");
        }
        if (!"postgres".equals(uri.getScheme()) && !"postgresql".equals(uri.getScheme())) {
            throw new IllegalArgumentException("Database URL must start with postgres:// or postgresql://");
        }
        if (uri.getHost() == null || uri.getRawUserInfo() == null) {
            throw new IllegalArgumentException("Database URL must include a host, user and password");
        }
        String database = uri.getRawPath() == null ? "" : uri.getRawPath().replaceFirst("^/", "");
        if (database.isEmpty()) {
            throw new IllegalArgumentException("Database URL must include a database name");
        }

        String[] userInfo = uri.getRawUserInfo().split(":", 2);
        String username = decode(userInfo[0]);
        String password = userInfo.length > 1 ? decode(userInfo[1]) : "";

        StringBuilder jdbcUrl = new StringBuilder("jdbc:postgresql://").append(uri.getHost());
        if (uri.getPort() != -1) {
            jdbcUrl.append(':').append(uri.getPort());
        }
        jdbcUrl.append('/').append(database);
        String query = jdbcQuery(uri.getRawQuery());
        if (!query.isEmpty()) {
            jdbcUrl.append('?').append(query);
        }
        return new PostgresUri(jdbcUrl.toString(), username, password);
    }

    private static String jdbcQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return "";
        }
        StringJoiner query = new StringJoiner("&");
        for (String parameter : rawQuery.split("&")) {
            if (parameter.isEmpty()) {
                continue;
            }
            String[] pair = parameter.split("=", 2);
            String name = JDBC_PARAMETER_NAMES.getOrDefault(pair[0], pair[0]);
            query.add(pair.length > 1 ? name + "=" + pair[1] : name);
        }
        return query.toString();
    }

    /** Percent-decodes a URI component. Unlike form encoding, '+' stays a plus sign. */
    private static String decode(String component) {
        return URLDecoder.decode(component.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return "PostgresUri[jdbcUrl=" + jdbcUrl + ", username=" + username + ", password=***]";
    }
}
