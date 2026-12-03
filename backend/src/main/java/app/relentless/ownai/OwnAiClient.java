package app.relentless.ownai;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** Sends one request to a person's own AI and reads the answer back (ADR 0013). */
@Component
class OwnAiClient {

    private final ProviderHttp http;

    OwnAiClient(ProviderHttp http) {
        this.http = http;
    }

    /** The answer, as a Messages API message. */
    ObjectNode send(Target target, JsonNode request, Map<String, String> headers, Duration timeout) {
        WireFormat format = WireFormat.of(target.provider().format());
        WireFormat.ProviderRequest call = format.request(target, request, headers);
        byte[] body = Translation.JSON.writeValueAsBytes(call.body());
        ProviderHttp.Answer answer =
                http.postJson(target.provider().speaker(), call.url(), call.headers(), body, timeout);
        if (!answer.ok()) {
            throw failure(target.provider(), answer.status());
        }
        JsonNode parsed;
        try {
            parsed = Translation.JSON.readTree(answer.body());
        } catch (JacksonException e) {
            throw new OwnAiException(
                    OwnAiException.Reason.BAD_ANSWER,
                    target.provider().speaker() + " sent an answer that couldn't be read.");
        }
        return format.answer(target, parsed);
    }

    /** The model names the provider lists for this key, where it has a list. */
    List<String> models(Target target, Duration timeout) {
        WireFormat format = WireFormat.of(target.provider().format());
        ProviderHttp.Answer answer = http.get(
                target.provider().speaker(), target.resolve(format.modelsPath()), format.authHeaders(target), timeout);
        if (!answer.ok()) {
            throw failure(target.provider(), answer.status());
        }
        List<String> ids = new ArrayList<>();
        try {
            JsonNode parsed = Translation.JSON.readTree(answer.body());
            JsonNode list = parsed.has("data") ? parsed.get("data") : parsed.path("models");
            for (JsonNode model : list) {
                String id = model.path("id").asString(model.path("name").asString(""));
                if (id.startsWith("models/")) {
                    id = id.substring("models/".length());
                }
                if (!id.isBlank()) {
                    ids.add(id);
                }
            }
        } catch (JacksonException e) {
            throw new OwnAiException(
                    OwnAiException.Reason.BAD_ANSWER, target.provider().speaker() + "'s model list couldn't be read.");
        }
        return ids.stream().distinct().sorted().toList();
    }

    /** A failed status in words that name the provider and say what to do (FR-OWN-05). Never the provider's own message. */
    static OwnAiException failure(ProviderCatalogue.Provider provider, int status) {
        String name = provider.speaker();
        return switch (status) {
            case 401 ->
                new OwnAiException(
                        OwnAiException.Reason.KEY_REFUSED, name + " refused your key. Check it in Your own AI.");
            case 402, 403 ->
                new OwnAiException(
                        OwnAiException.Reason.NOT_ALLOWED,
                        name + " didn't allow the request. Check your account has credit and can use this model.");
            case 404 ->
                new OwnAiException(
                        OwnAiException.Reason.UNKNOWN_MODEL,
                        name + " doesn't know this model, or the address is wrong. Check them in Your own AI.");
            case 408, 504 -> new OwnAiException(OwnAiException.Reason.TIMEOUT, name + " didn't answer in time.");
            case 429 ->
                new OwnAiException(
                        OwnAiException.Reason.RATE_LIMITED,
                        name + " is limiting your requests right now. Try again in a minute.");
            case 400, 413, 422 ->
                new OwnAiException(
                        OwnAiException.Reason.REJECTED, name + " couldn't take this request with your model.");
            default ->
                new OwnAiException(
                        OwnAiException.Reason.UNAVAILABLE, name + " isn't answering right now. Try again soon.");
        };
    }
}
