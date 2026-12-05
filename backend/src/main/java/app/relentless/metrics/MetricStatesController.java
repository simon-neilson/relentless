package app.relentless.metrics;

import app.relentless.common.web.CurrentUser;
import app.relentless.metrics.MetricStatesApi.IgnoreMetricRequest;
import app.relentless.metrics.MetricStatesApi.MetricStateView;
import app.relentless.metrics.MetricStatesApi.MetricStates;
import app.relentless.metrics.MetricStatesApi.NotTrackedRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/metrics")
@Tag(name = "Metric states", description = "Where each metric comes from and whether it's arriving (SPEC §4.28)")
class MetricStatesController {

    private final MetricStateService states;

    MetricStatesController(MetricStateService states) {
        this.states = states;
    }

    @GetMapping("/states")
    @Operation(
            operationId = "getMetricStates",
            summary = "Each metric's state: coming in, late, no source or ignored",
            description = "A metric with no source isn't shown or used; a late one is shown with the (!) (FR-MET-02)."
                    + " Metrics the stats service doesn't know are left out. At most 80 are checked.")
    MetricStates get(
            CurrentUser user,
            @Parameter(description = "Such as sleep.duration, measurement.waist or activity.steps") @RequestParam
                    List<String> metrics) {
        return states.states(user.id(), metrics);
    }

    @GetMapping("/key")
    @Operation(
            operationId = "getKeyMetrics",
            summary = "The person's key metrics and what's coming in (FR-MET-05)",
            description = "The source map's key metrics, then any other metric an active goal measures.")
    MetricStates key(CurrentUser user) {
        return states.keyMetrics(user.id());
    }

    @PostMapping("/ignored")
    @Operation(
            operationId = "ignoreMetric",
            summary = "Ignore a late metric until newer data of it arrives (FR-MET-04)")
    MetricStateView ignore(CurrentUser user, @Valid @RequestBody IgnoreMetricRequest request) {
        return states.ignore(user.id(), request.metric());
    }

    @DeleteMapping("/ignored/{metric}")
    @Operation(operationId = "stopIgnoringMetric", summary = "Stop ignoring a metric")
    MetricStateView stopIgnoring(CurrentUser user, @PathVariable String metric) {
        return states.stopIgnoring(user.id(), metric);
    }

    @PutMapping("/{metric}/not-tracked")
    @Operation(
            operationId = "setMetricNotTracked",
            summary = "Mark a key metric I don't track this, or put it back (FR-MET-05)")
    MetricStateView notTracked(CurrentUser user, @PathVariable String metric, @RequestBody NotTrackedRequest request) {
        return states.notTracked(user.id(), metric, request.notTracked());
    }
}
