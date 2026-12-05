package app.relentless.sharing;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A manager's People and profile (SPEC FR-SHR-01, FR-SHR-02, FR-SHR-06). Managers only; 404 to anyone else. */
@RestController
@Tag(name = "People", description = "For managers: the people sharing with you, and your code (SPEC §4.26)")
class PeopleController {

    private final PeopleService people;
    private final PersonService person;

    PeopleController(PeopleService people, PersonService person) {
        this.people = people;
        this.person = person;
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

    @PutMapping("/api/v1/me/manager/only")
    @Operation(
            operationId = "setManagerOnly",
            summary = "Use Relentless only for the people you look after, or for yourself too",
            description = "true skips your own health consents and setup and opens on People (FR-SHR-01).")
    SharingApi.ManagerProfileResponse managerOnly(
            CurrentUser user, @Valid @RequestBody SharingApi.ManagerOnlyRequest request) {
        return people.setManagerOnly(user.id(), request.managerOnly());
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

    @GetMapping("/api/v1/people/{shareId}/overview")
    @Operation(
            operationId = "getPersonOverview",
            summary = "A person's Overview",
            description = "Their shared goals, this week and the last 8, the latest records and the block's place."
                    + " 404 unless they share with you now.")
    PersonApi.PersonOverview overview(CurrentUser user, @PathVariable UUID shareId) {
        return person.overview(user.id(), shareId);
    }

    @GetMapping("/api/v1/people/{shareId}/sessions")
    @Operation(
            operationId = "getPersonSessions",
            summary = "A person's sessions in shared categories",
            description = "Finished sessions from one day to another, newest first: the last 12 weeks by default,"
                    + " at most 400 days.")
    PersonApi.PersonSessions sessions(
            CurrentUser user,
            @PathVariable UUID shareId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return person.sessions(user.id(), shareId, from, to);
    }

    @GetMapping("/api/v1/people/{shareId}/sessions/{sessionId}")
    @Operation(operationId = "getPersonSession", summary = "A shared session's summary with every set")
    PersonApi.PersonSession session(CurrentUser user, @PathVariable UUID shareId, @PathVariable UUID sessionId) {
        return person.session(user.id(), shareId, sessionId);
    }

    @GetMapping("/api/v1/people/{shareId}/exercises")
    @Operation(operationId = "getPersonExercises", summary = "The exercises a person did in shared sessions")
    PersonApi.PersonExercises exercises(CurrentUser user, @PathVariable UUID shareId) {
        return person.exercises(user.id(), shareId);
    }

    @GetMapping("/api/v1/people/{shareId}/exercises/{exerciseId}")
    @Operation(operationId = "getPersonExercise", summary = "An exercise's records and history, from shared sessions")
    PersonApi.PersonExercise exercise(CurrentUser user, @PathVariable UUID shareId, @PathVariable UUID exerciseId) {
        return person.exercise(user.id(), shareId, exerciseId);
    }

    @GetMapping("/api/v1/people/{shareId}/plan")
    @Operation(
            operationId = "getPersonPlan",
            summary = "The active block's grid, with its shared sessions",
            description = "404 when no block of shared sessions is running.")
    PersonApi.PersonPlan plan(CurrentUser user, @PathVariable UUID shareId) {
        return person.plan(user.id(), shareId);
    }

    @GetMapping("/api/v1/people/{shareId}/body")
    @Operation(
            operationId = "getPersonBody",
            summary = "A person's weight trend and tape measurements",
            description = "Only when they share body measurements; 404 otherwise. days: 30, 90 (the default), 180"
                    + " or 365.")
    PersonApi.PersonBody body(
            CurrentUser user, @PathVariable UUID shareId, @RequestParam(required = false) Integer days) {
        return person.body(user.id(), shareId, days);
    }

    @PatchMapping("/api/v1/people/{shareId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "labelPerson",
            summary = "Your own label for someone",
            description = "Only you see it; blank clears it. 404 unless they share with you now.")
    void label(CurrentUser user, @PathVariable UUID shareId, @Valid @RequestBody PeopleApi.PersonLabelRequest request) {
        people.label(user.id(), shareId, request.label());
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
