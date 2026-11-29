package app.relentless.support;

import java.util.Base64;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads a JWT's claims without verifying it, to check what the API issued. */
public final class Jwts {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private Jwts() {}

    public static JsonNode claims(String jwt) {
        String payload = jwt.split("\\.")[1];
        return JSON.readTree(Base64.getUrlDecoder().decode(payload));
    }
}
