package app.relentless.bodyphoto;

import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.privacy.AuditActor;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The coach's body photo tools (SPEC §6.4, FR-PHOTO-08): the figures, and at most two processed images.
 * Never an original: there isn't one.
 */
@Configuration
class BodyPhotoCoachTools {

    static final int MAX_IMAGES = 2;
    static final int DEFAULT_DAYS = 180;

    @Bean
    CoachTool getBodyPhotosTool(
            BodyPhotoService service,
            BodyPhotoAnalysisService analyses,
            RowLevelSecurity rls,
            PlatformTransactionManager tm,
            JsonMapper json) {
        TransactionTemplate tx = new TransactionTemplate(tm);
        return new CoachTool() {
            @Override
            public String name() {
                return "get_body_photos";
            }

            @Override
            public String description() {
                return "The person's body progress photos in a date range (the last 180 days by default): each"
                        + " photo's id, date, pose (FRONT, SIDE, BACK) and figures. A figure is a width (front,"
                        + " back) or depth (side) at a level (neck, shoulders, chest, upperArm, waist, hips, thigh)"
                        + " as a fraction of the body's height in that same photo, with its ±, or why it wasn't"
                        + " measured. changes compares each photo with the one of the same pose before it, in"
                        + " percent with ±; real means bigger than the uncertainty. circumferences, on days with"
                        + " a front and a side photo, estimate cm, calibrated against the person's tape"
                        + " measurements where they exist. A ± is wider when the pose was half turned or the head or"
                        + " feet were out of frame. nearby lists the measurements (weight, waist and so on) logged"
                        + " closest to each photo's day, within a few days, with daysAway: the further away, the less"
                        + " they say about that photo. Photos are the reality check: when a real change, or"
                        + " no change, across several photos contradicts logged intake, burn or weight, trust the"
                        + " photos and say which logged numbers look wrong and why. When the changes aren't real"
                        + " (within ±), say the photos can't tell yet. analysis, when present, is the fat and"
                        + " muscle comparison with the photo before it (see analyse_body_photos); a photo without"
                        + " one hasn't been analysed yet.";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return Map.of(
                        "type", "object",
                        "properties",
                                Map.of(
                                        "from", Map.of("type", "string", "format", "date"),
                                        "to", Map.of("type", "string", "format", "date")),
                        "required", List.of());
            }

            @Override
            public boolean citable() {
                return true;
            }

            @Override
            public ToolResult call(ToolCall call) {
                LocalDate to = date(call.input(), "to", call.today());
                LocalDate from = date(call.input(), "from", to.minusDays(DEFAULT_DAYS));
                if (to.isBefore(from)) {
                    return ToolResult.error(json.createObjectNode().put("error", "from must be before to."));
                }
                record Found(
                        List<BodyPhotosApi.BodyPhotoView> views,
                        Map<UUID, List<BodyPhotoService.NearbyMeasurement>> nearby,
                        Map<UUID, BodyPhotosApi.BodyPhotoAnalysis> analyses) {}
                Found found = tx.execute(status -> {
                    rls.bindUser(call.userId());
                    List<BodyPhotosApi.BodyPhotoView> v = service.viewsBound(call.userId(), from, to, false);
                    Map<UUID, List<BodyPhotoService.NearbyMeasurement>> nearby = service.nearbyBound(call.userId(), v);
                    return new Found(v, nearby, analyses.keptBound(call.userId(), v, nearby));
                });
                List<BodyPhotosApi.BodyPhotoView> views = found.views();
                ObjectNode out = json.createObjectNode();
                out.put("from", from.toString());
                out.put("to", to.toString());
                ArrayNode list = out.putArray("photos");
                for (BodyPhotosApi.BodyPhotoView v : views) {
                    ObjectNode node = json.valueToTree(v);
                    node.remove("frame");
                    node.remove("deleted");
                    node.remove("purged");
                    node.remove("createdAt");
                    node.set("nearby", json.valueToTree(found.nearby().getOrDefault(v.id(), List.of())));
                    BodyPhotosApi.BodyPhotoAnalysis analysis = found.analyses().get(v.id());
                    if (analysis != null) {
                        node.set("analysis", forCoach(json, analysis));
                    }
                    list.add(node);
                }
                if (views.isEmpty()) {
                    out.put("note", "No body photos in this range.");
                }
                return ToolResult.ok(out);
            }
        };
    }

    @Bean
    CoachTool viewBodyPhotosTool(
            BodyPhotoService service, RowLevelSecurity rls, PlatformTransactionManager tm, JsonMapper json) {
        TransactionTemplate tx = new TransactionTemplate(tm);
        return new CoachTool() {
            @Override
            public String name() {
                return "view_body_photos";
            }

            @Override
            public String description() {
                return "See up to two processed body photos of the same pose, by id from get_body_photos, usually"
                        + " the latest and an earlier one. They show the body only, in grey on white, lined up to"
                        + " the same frame and scale, so you can see changes the figures can't, such as muscle"
                        + " definition or where fat came off. Use it only when looking would change what you say.";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return Map.of(
                        "type", "object",
                        "properties", Map.of("ids", Map.of("type", "array", "items", Map.of("type", "string"))),
                        "required", List.of("ids"));
            }

            @Override
            public ToolResult call(ToolCall call) {
                Set<UUID> ids = new LinkedHashSet<>();
                for (JsonNode id : call.input().path("ids")) {
                    try {
                        ids.add(UUID.fromString(id.asString()));
                    } catch (IllegalArgumentException e) {
                        return ToolResult.error(json.createObjectNode().put("error", "Each id is a photo id."));
                    }
                }
                if (ids.isEmpty() || ids.size() > MAX_IMAGES) {
                    return ToolResult.error(json.createObjectNode().put("error", "Give one or two photo ids."));
                }
                return tx.execute(status -> {
                    rls.bindUser(call.userId());
                    if (!service.coachCanSee(call.userId())) {
                        return ToolResult.error(
                                json.createObjectNode()
                                        .put(
                                                "error",
                                                "The person hasn't allowed the coach to see their body photos. Use the figures."));
                    }
                    Set<BodyPose> poses = new LinkedHashSet<>();
                    for (UUID id : ids) {
                        poses.add(service.poseBound(call.userId(), id));
                    }
                    if (poses.size() > 1) {
                        return ToolResult.error(
                                json.createObjectNode().put("error", "Compare photos of the same pose."));
                    }
                    List<ToolResult.Image> images = new ArrayList<>();
                    for (UUID id : ids) {
                        byte[] png = service.imageBound(call.userId(), id, AuditActor.SYSTEM);
                        images.add(new ToolResult.Image("Photo " + id + ":", onWhite(png)));
                    }
                    ObjectNode out = json.createObjectNode();
                    out.put("shown", images.size());
                    return ToolResult.withImages(out, images);
                });
            }
        };
    }

    @Bean
    CoachTool analyseBodyPhotosTool(
            BodyPhotoService service,
            BodyPhotoAnalysisService analyses,
            RowLevelSecurity rls,
            PlatformTransactionManager tm,
            JsonMapper json) {
        TransactionTemplate tx = new TransactionTemplate(tm);
        return new CoachTool() {
            @Override
            public String name() {
                return "analyse_body_photos";
            }

            @Override
            public String description() {
                return "The fat and muscle comparison of two body photos of the same pose, by id from"
                        + " get_body_photos (usually the latest and one from weeks or months before), or of one"
                        + " photo on its own. For each region (shoulders, chest, arms, back, waist, hips, legs):"
                        + " fat and muscle LESS, SAME or MORE, the definition now, a confidence and a note. Also a"
                        + " body-fat range for each photo, a verdict (FAT_LOSS, MUSCLE_GAIN, RECOMPOSITION,"
                        + " FAT_GAIN, MUSCLE_LOSS, FAT_AND_MUSCLE_LOSS, FAT_AND_MUSCLE_GAIN, NO_CLEAR_CHANGE) with"
                        + " its confidence, and, when a weight was logged near both photos, the fat and lean change"
                        + " in kg with ±. Every confidence is already capped by the photos' quality (qualityCap);"
                        + " limits says what held it back. A kept analysis is free; a new one costs about A$0.10"
                        + " and needs the person to have let the coach see their photos, so prefer pairs some weeks"
                        + " apart and don't analyse every pair. Below 0.5 confidence, say the photos can't tell.";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return Map.of(
                        "type", "object",
                        "properties", Map.of("ids", Map.of("type", "array", "items", Map.of("type", "string"))),
                        "required", List.of("ids"));
            }

            @Override
            public boolean citable() {
                return true;
            }

            @Override
            public ToolResult call(ToolCall call) {
                List<UUID> ids = new ArrayList<>();
                for (JsonNode id : call.input().path("ids")) {
                    try {
                        UUID parsed = UUID.fromString(id.asString());
                        if (!ids.contains(parsed)) {
                            ids.add(parsed);
                        }
                    } catch (IllegalArgumentException e) {
                        return ToolResult.error(json.createObjectNode().put("error", "Each id is a photo id."));
                    }
                }
                if (ids.isEmpty() || ids.size() > MAX_IMAGES) {
                    return ToolResult.error(json.createObjectNode().put("error", "Give one or two photo ids."));
                }
                boolean canSee = tx.execute(status -> {
                    rls.bindUser(call.userId());
                    return service.coachCanSee(call.userId());
                });
                BodyPhotosApi.BodyPhotoAnalysisResult result;
                try {
                    result = analyses.analyse(call.userId(), ids.get(0), ids.size() > 1 ? ids.get(1) : null, canSee);
                } catch (org.springframework.web.ErrorResponseException e) {
                    String detail = e.getBody().getDetail();
                    return ToolResult.error(json.createObjectNode()
                            .put("error", detail == null ? "Those photos can't be analysed." : detail));
                }
                if (result.analysis() == null) {
                    String why = switch (result.status()) {
                        case "OFF" -> "The person has turned body photo analysis off in AI settings.";
                        case "NO_AI_CONSENT" -> "The person hasn't agreed to AI processing.";
                        case "PAUSED" -> "AI is paused for this month's budget.";
                        default ->
                            canSee
                                    ? "The analysis failed. Use the figures, or try once more later."
                                    : "Not analysed yet, and the person hasn't allowed the coach to see their body"
                                            + " photos. Use the figures, or suggest they open the comparison in the app.";
                    };
                    return ToolResult.error(json.createObjectNode().put("error", why));
                }
                ObjectNode out = forCoach(json, result.analysis());
                out.put("photoId", result.photoId().toString());
                if (result.comparedWith() != null) {
                    out.put("comparedWith", result.comparedWith().toString());
                }
                return ToolResult.ok(out);
            }
        };
    }

    /** An analysis as the coach reads it: regions it can't see are left out. */
    static ObjectNode forCoach(JsonMapper json, BodyPhotosApi.BodyPhotoAnalysis analysis) {
        ObjectNode node = json.valueToTree(analysis);
        ArrayNode regions = node.putArray("regions");
        for (BodyPhotosApi.BodyPhotoRegion r : analysis.regions()) {
            if (r.visible()) {
                regions.add(json.valueToTree(r));
            }
        }
        return node;
    }

    private static LocalDate date(JsonNode input, String field, LocalDate otherwise) {
        JsonNode value = input.path(field);
        if (!value.isString() || value.asString().isBlank()) {
            return otherwise;
        }
        try {
            return LocalDate.parse(value.asString());
        } catch (DateTimeParseException e) {
            return otherwise;
        }
    }

    /** The processed image flattened onto white, so it reads the same whatever a viewer does with alpha. */
    static String onWhite(byte[] png) {
        try {
            BufferedImage in = ImageIO.read(new ByteArrayInputStream(png));
            BufferedImage out = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
            for (int y = 0; y < in.getHeight(); y++) {
                for (int x = 0; x < in.getWidth(); x++) {
                    int argb = in.getRGB(x, y);
                    double a = ((argb >>> 24) & 0xff) / 255.0;
                    int grey = argb & 0xff;
                    int v = (int) Math.round(grey * a + 255 * (1 - a));
                    out.getRaster().setSample(x, y, 0, v);
                }
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bytes);
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("Can't prepare the photo", e);
        }
    }
}
