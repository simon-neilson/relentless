package app.relentless.stats.working;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/stats/working")
@Tag(name = "Stats")
class WorkingController {

    private final WorkingSuggestionsService suggestions;

    WorkingController(WorkingSuggestionsService suggestions) {
        this.suggestions = suggestions;
    }

    @GetMapping("/suggestions")
    @Operation(
            operationId = "getWorkingSuggestions",
            summary = "The coach's suggested setting changes for a Show the working figure",
            description = "Written when first asked for and kept until the figure's data, settings or day change"
                    + " (FR-TRD-10). Can take a few seconds when they're being written. Never applies anything.")
    WorkingApi.WorkingSuggestions get(
            CurrentUser user,
            @RequestParam String figure,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return suggestions.suggestions(user.id(), figure, date);
    }

    @PostMapping("/suggestions/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "dismissWorkingSuggestion",
            summary = "Not now: hide a suggestion until the figure's data or settings change")
    void dismiss(CurrentUser user, @Valid @RequestBody WorkingApi.DismissSuggestionRequest request) {
        suggestions.dismiss(user.id(), request.figure(), request.key(), request.value());
    }
}
