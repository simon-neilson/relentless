package app.relentless.consent;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.util.List;

/** Request and response bodies for {@code /api/v1/me/consents}. */
public final class ConsentApi {

    private ConsentApi() {}

    public enum ConsentAction {
        GRANT,
        WITHDRAW
    }

    /** @param version the document version being agreed to; required to grant */
    public record ConsentDecision(
            @NotNull ConsentKind kind,
            @NotNull ConsentAction action,
            @Positive Integer version) {}

    public record RecordConsentsRequest(@NotEmpty List<@Valid @NotNull ConsentDecision> decisions) {}

    /**
     * @param current granted, not withdrawn, and at the current document version
     * @param grantedVersion the version of the latest grant, if any
     */
    public record ConsentStatus(
            ConsentKind kind,
            int currentVersion,
            Integer grantedVersion,
            Instant grantedAt,
            Instant withdrawnAt,
            boolean current) {}

    /** @param complete every consent is current, so onboarding can continue */
    public record ConsentsResponse(boolean complete, List<ConsentStatus> consents) {}
}
