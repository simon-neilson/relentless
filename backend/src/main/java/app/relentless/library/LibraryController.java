package app.relentless.library;

import app.relentless.common.web.CurrentUser;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.MealSlot;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/library")
@Tag(name = "Library", description = "Your usual foods, meals and activities (FR-FOOD-05, FR-FOOD-09, FR-ACT-04)")
class LibraryController {

    private static final String IDEMPOTENCY = "Idempotency-Key";

    private final LibraryService library;

    LibraryController(LibraryService library) {
        this.library = library;
    }

    @GetMapping("/chips")
    @Operation(operationId = "getLibraryChips", summary = "The one-tap chips, most used first")
    LibraryApi.ChipsResponse chips(CurrentUser user, @RequestParam(required = false) MealSlot slot) {
        return library.chips(user.id(), slot);
    }

    @GetMapping("/suggestions")
    @Operation(operationId = "getLibrarySuggestions", summary = "Foods and meals you log often, offered for saving")
    LibraryApi.SuggestionsResponse suggestions(CurrentUser user) {
        return library.suggestions(user.id());
    }

    // --- Foods ---

    @GetMapping("/foods")
    @Operation(operationId = "getLibraryFoods", summary = "Your library foods")
    LibraryApi.FoodsResponse foods(CurrentUser user) {
        return library.foods(user.id());
    }

    @PostMapping("/foods")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createLibraryFood", summary = "Add a food to your library")
    LibraryApi.FoodItemView createFood(CurrentUser user, @Valid @RequestBody LibraryApi.FoodItemInput input) {
        return library.createFood(user.id(), input);
    }

    @PostMapping("/foods/from-entry/{entryId}")
    @Operation(
            operationId = "saveLibraryFoodFromEntry",
            summary = "Save a logged food to your library, per 100 g, 100 ml, piece or serving, and link its entries")
    LibraryApi.FoodSavedFromEntry saveFromEntry(
            CurrentUser user,
            @PathVariable UUID entryId,
            @RequestHeader(value = IDEMPOTENCY, required = false) String key) {
        return library.saveFromEntry(user.id(), entryId, key);
    }

    @PutMapping("/foods/{id}")
    @Operation(operationId = "updateLibraryFood", summary = "Change a library food")
    LibraryApi.FoodItemView updateFood(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody LibraryApi.FoodItemInput input) {
        return library.updateFood(user.id(), id, input);
    }

    @DeleteMapping("/foods/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "archiveLibraryFood", summary = "Remove a food from your library")
    void archiveFood(
            CurrentUser user, @PathVariable UUID id, @RequestParam(required = false) @Nullable Long expectedVersion) {
        library.archiveFood(user.id(), id, expectedVersion);
    }

    @PostMapping("/foods/{id}/log")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "logLibraryFood", summary = "Log a library food, with no AI call")
    EntriesApi.ChangeResult logFood(
            CurrentUser user,
            @PathVariable UUID id,
            @RequestHeader(value = IDEMPOTENCY, required = false) String key,
            @Valid @RequestBody LibraryApi.LogFoodRequest request) {
        return library.logFood(user.id(), id, request, key);
    }

    @GetMapping("/foods/day")
    @Operation(
            operationId = "getLibraryFoodsOnDay",
            summary = "Each library food's latest entry on a day, for its chip's count (D76)")
    LibraryApi.FoodsOnDayResponse foodsOnDay(
            CurrentUser user, @RequestParam(required = false) java.time.LocalDate date) {
        return library.foodsOnDay(user.id(), date);
    }

    @PostMapping("/foods/{id}/tap")
    @Operation(
            operationId = "tapLibraryFood",
            summary = "A tap on a food's chip: one serve more on the day's entry of it, or one serve logged (D76)")
    EntriesApi.ChangeResult tapFood(
            CurrentUser user,
            @PathVariable UUID id,
            @RequestHeader(value = IDEMPOTENCY, required = false) String key,
            @Valid @RequestBody LibraryApi.LogFoodRequest request) {
        return library.tapFood(user.id(), id, request, key);
    }

    @PutMapping("/foods/{id}/day")
    @Operation(
            operationId = "setLibraryFoodOnDay",
            summary = "Set how much of a food the day holds, in serves or its unit; logs it when there's none (D76)")
    EntriesApi.ChangeResult setFoodOnDay(
            CurrentUser user,
            @PathVariable UUID id,
            @RequestHeader(value = IDEMPOTENCY, required = false) String key,
            @Valid @RequestBody LibraryApi.LogFoodRequest request) {
        return library.setFoodOnDay(user.id(), id, request, key);
    }

    // --- Meals ---

    @GetMapping("/meals")
    @Operation(operationId = "getLibraryMeals", summary = "Your meal templates")
    LibraryApi.MealsResponse meals(CurrentUser user) {
        return library.meals(user.id());
    }

    @PostMapping("/meals")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createLibraryMeal", summary = "Save foods you eat together as a meal")
    LibraryApi.MealTemplateView createMeal(CurrentUser user, @Valid @RequestBody LibraryApi.MealTemplateInput input) {
        return library.createMeal(user.id(), input);
    }

    @PutMapping("/meals/{id}")
    @Operation(operationId = "updateLibraryMeal", summary = "Change a meal template")
    LibraryApi.MealTemplateView updateMeal(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody LibraryApi.MealTemplateInput input) {
        return library.updateMeal(user.id(), id, input);
    }

    @DeleteMapping("/meals/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "archiveLibraryMeal", summary = "Remove a meal template")
    void archiveMeal(
            CurrentUser user, @PathVariable UUID id, @RequestParam(required = false) @Nullable Long expectedVersion) {
        library.archiveMeal(user.id(), id, expectedVersion);
    }

    @PostMapping("/meals/{id}/log")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "logLibraryMeal", summary = "Log a whole meal, with no AI call")
    EntriesApi.ChangeResult logMeal(
            CurrentUser user,
            @PathVariable UUID id,
            @RequestHeader(value = IDEMPOTENCY, required = false) String key,
            @Valid @RequestBody LibraryApi.LogMealRequest request) {
        return library.logMeal(user.id(), id, request, key);
    }

    // --- Activities ---

    @GetMapping("/activities")
    @Operation(operationId = "getLibraryActivities", summary = "Your habitual activities")
    LibraryApi.ActivitiesResponse activities(CurrentUser user) {
        return library.activities(user.id());
    }

    @PostMapping("/activities")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createLibraryActivity", summary = "Add a habitual activity")
    LibraryApi.ActivityItemView createActivity(
            CurrentUser user, @Valid @RequestBody LibraryApi.ActivityItemInput input) {
        return library.createActivity(user.id(), input);
    }

    @PutMapping("/activities/{id}")
    @Operation(operationId = "updateLibraryActivity", summary = "Change a habitual activity's typical burn")
    LibraryApi.ActivityItemView updateActivity(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody LibraryApi.ActivityItemInput input) {
        return library.updateActivity(user.id(), id, input);
    }

    @DeleteMapping("/activities/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "archiveLibraryActivity", summary = "Remove a habitual activity")
    void archiveActivity(
            CurrentUser user, @PathVariable UUID id, @RequestParam(required = false) @Nullable Long expectedVersion) {
        library.archiveActivity(user.id(), id, expectedVersion);
    }

    @PostMapping("/activities/{id}/log")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "logLibraryActivity", summary = "Log a habitual activity, with no AI call")
    EntriesApi.ChangeResult logActivity(
            CurrentUser user,
            @PathVariable UUID id,
            @RequestHeader(value = IDEMPOTENCY, required = false) String key,
            @Valid @RequestBody LibraryApi.LogActivityRequest request) {
        return library.logActivity(user.id(), id, request, key);
    }
}
