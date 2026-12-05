package app.relentless.recap;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/recap")
@Tag(name = "Your week", description = "A week told as a short story, worked out by code (FR-COACH-11)")
class RecapController {

    private final RecapService recaps;

    RecapController(RecapService recaps) {
        this.recaps = recaps;
    }

    @GetMapping("/week")
    @Operation(
            operationId = "getWeekRecap",
            summary = "A week's story",
            description = "How the week went: its goals, moments, sessions, figures, food (only while food is in use)"
                    + " and what next week needs. Worked out by code, with no AI (FR-COACH-11).")
    RecapApi.WeekRecap week(
            CurrentUser user,
            @Parameter(description = "Any day in the week; the last week that has ended when left out")
                    @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate start) {
        return recaps.week(user.id(), start);
    }

    @GetMapping("/weeks")
    @Operation(operationId = "listWeekRecaps", summary = "The weeks with a story, newest first (FR-COACH-11)")
    List<RecapApi.RecapWeekItem> weeks(CurrentUser user) {
        return recaps.weeks(user.id());
    }
}
