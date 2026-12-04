package app.relentless.sharing;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A manager's People and profile (SPEC FR-SHR-01, FR-SHR-02, FR-SHR-06). Managers only; 404 to anyone else. */
@RestController
@Tag(name = "People", description = "For managers: the people sharing with you, and your code (SPEC §4.26)")
class PeopleController {

    private final PeopleService people;

    PeopleController(PeopleService people) {
        this.people = people;
    }

    @GetMapping("/api/v1/me/manager")
    @Operation(
            operationId = "getManagerProfile",
            summary = "Your manager profile",
            description = "The name and title people see, and whether you've accepted the Manager terms."
                    + " 404 if you aren't a manager.")
    SharingApi.ManagerProfileResponse profile(CurrentUser user) {
        return people.profile(user.id());
    }

    @PatchMapping("/api/v1/me/manager")
    @Operation(operationId = "updateManagerProfile", summary = "Change the name and title people see")
    SharingApi.ManagerProfileResponse updateProfile(
            CurrentUser user, @Valid @RequestBody SharingApi.ManagerProfileUpdate update) {
        return people.updateProfile(user.id(), update);
    }

    @PostMapping("/api/v1/me/manager/terms")
    @Operation(
            operationId = "acceptManagerTerms",
            summary = "Accept the Manager terms",
            description = "At their current version, before making a code (FR-SHR-11).")
    SharingApi.ManagerProfileResponse acceptTerms(
            CurrentUser user, @Valid @RequestBody SharingApi.ManagerTermsRequest request) {
        return people.acceptTerms(user.id(), request.version());
    }

    @GetMapping("/api/v1/people")
    @Operation(
            operationId = "getPeople",
            summary = "The people sharing with you",
            description = "Each with what they share and their latest training, and your code.")
    PeopleApi.PeopleResponse list(CurrentUser user) {
        return people.people(user.id());
    }

    @GetMapping("/api/v1/people/code")
    @Operation(operationId = "getPeopleCode", summary = "Your code, and what it asks for. 404 until you make one")
    PeopleApi.PeopleCode code(CurrentUser user) {
        return people.code(user.id());
    }

    @GetMapping("/api/v1/people/code/options")
    @Operation(operationId = "getPeopleCodeOptions", summary = "The categories a code can ask for")
    PeopleApi.PeopleAskOptions options() {
        return people.askOptions();
    }

    @PostMapping("/api/v1/people/code")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "createPeopleCode",
            summary = "Make a new code",
            description = "With what it asks for. The old code stops letting anyone new in; shares already made"
                    + " stay. 409 until the Manager terms are accepted.")
    PeopleApi.PeopleCode newCode(CurrentUser user, @Valid @RequestBody PeopleApi.PeopleCodeRequest request) {
        return people.newCode(user.id(), request);
    }

    @DeleteMapping("/api/v1/people/{shareId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "removePerson",
            summary = "Stop following someone",
            description = "Their sharing with you ends; nothing of theirs changes.")
    void remove(CurrentUser user, @PathVariable UUID shareId) {
        people.remove(user.id(), shareId);
    }
}
