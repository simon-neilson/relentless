package app.relentless.settings;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/settings")
@Tag(name = "Settings", description = "User and engine settings (FR-SET-01, FR-SET-02)")
class SettingsController {

    private final SettingsService settings;

    SettingsController(SettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    @Operation(operationId = "getSettings", summary = "Every setting, with its default and whether you've changed it")
    SettingsApi.SettingsResponse get(CurrentUser user) {
        return settings.get(user.id());
    }

    @PatchMapping(consumes = {"application/merge-patch+json", "application/json"})
    @Operation(
            operationId = "updateSettings",
            summary = "Change settings",
            description = "A JSON merge patch keyed by setting, such as {\"day.cutoffHour\": 4}."
                    + " Null resets a setting to its default.")
    SettingsApi.SettingsResponse update(CurrentUser user, @RequestBody Map<String, JsonNode> changes) {
        return settings.update(user.id(), changes);
    }
}
