package app.relentless.health;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The detailed connection health check (FR-SET-05). It needs sign-in: the public
 * {@code /actuator/health} says only up or down.
 */
@RestController
@RequestMapping("/api/v1/health")
@Tag(name = "Connection health")
class HealthController {

    private final ConnectionHealthService health;

    HealthController(ConnectionHealthService health) {
        this.health = health;
    }

    @GetMapping
    @Operation(
            operationId = "getConnectionHealth",
            summary = "Check each service the server depends on",
            description = "The database, data encryption, the AI service, each AI helper, the AI budget and device"
                    + " sync, each with a state and a reason code. Shared services are checked at most every"
                    + " 30 seconds.")
    HealthApi.ConnectionHealth check(CurrentUser user) {
        return health.check(user.id());
    }
}
