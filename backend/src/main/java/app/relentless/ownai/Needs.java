package app.relentless.ownai;

import tools.jackson.databind.JsonNode;

/**
 * What a request needs from a model (FR-OWN-04), read from the request itself, so a new task or a
 * new tool is covered without a list to keep up to date.
 */
record Needs(boolean tools, boolean images, boolean documents, boolean structured) {

    static Needs of(JsonNode request) {
        boolean tools = request.path("tools").size() > 0;
        boolean[] images = {false};
        boolean[] documents = {false};
        for (JsonNode message : request.path("messages")) {
            scan(message.path("content"), images, documents);
        }
        boolean structured = Translation.answerSchema(request) != null;
        return new Needs(tools, images[0], documents[0], structured);
    }

    private static void scan(JsonNode content, boolean[] images, boolean[] documents) {
        if (!content.isArray()) {
            return;
        }
        for (JsonNode block : content) {
            switch (block.path("type").asString()) {
                case "image" -> images[0] = true;
                case "document" -> {
                    if (!"text".equals(block.path("source").path("type").asString())) {
                        documents[0] = true;
                    }
                }
                case "tool_result" -> scan(block.path("content"), images, documents);
                default -> {}
            }
        }
    }

    /**
     * The first thing the model or provider can't do, as words for the person; null when it can do
     * it all. A missing structured-answer ability isn't a reason: the schema goes in the
     * instructions instead and the answer is validated as always (FR-OWN-04).
     */
    String missing(Abilities abilities, ProviderCatalogue.Provider provider) {
        if (!abilities.answers()) {
            return "answer";
        }
        if (tools && !abilities.tools()) {
            return "use your data";
        }
        if (images && !abilities.images()) {
            return "read photos";
        }
        if (documents && !provider.documents()) {
            return "read documents";
        }
        return null;
    }
}
