package app.relentless.library;

import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.MealSlot;
import app.relentless.logging.Provenance;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Request and response shapes for {@code /api/v1/library} (FR-FOOD-05, FR-FOOD-09, FR-ACT-04). */
public final class LibraryApi {

    private LibraryApi() {}

    /**
     * A food, with nutrition per its basis: per 100 g, per 100 ml, per piece or per serving.
     *
     * @param servingNote what one piece or serving is, such as "1 medium banana"; for a food per 100 g
     *     or per 100 ml, what its standard serve is called, such as "1 cup"
     * @param serveSize for a food per 100 g or per 100 ml, its standard serve in grams or
     *     millilitres (D76); ignored for any other basis, whose serve is one piece or serving
     * @param expectedVersion on a change, the {@code version} it was made from: one changed on another
     *     device since is refused with 409 {@code CHANGED_ELSEWHERE} (FR-SYNC-05); null doesn't check
     */
    public record FoodItemInput(
            @NotBlank @Size(max = 120) String name,
            @Schema(nullable = true) @Size(max = 10) List<@NotBlank @Size(max = 60) String> aliases,
            @NotNull FoodBasis basis,
            @Schema(nullable = true) @Size(max = 120) String servingNote,

            @Schema(nullable = true) @DecimalMin("0.1") @DecimalMax("10000")
            BigDecimal serveSize,

            @NotNull @DecimalMin("0") @DecimalMax("20000") BigDecimal kcal,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal proteinG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal carbsG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal fatG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal sugarG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal fibreG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("100")
            BigDecimal alcoholStd,

            @Schema(nullable = true) Provenance provenance,
            @Schema(nullable = true) @Nullable Long expectedVersion) {}

    public record FoodItemView(
            UUID id,
            String name,
            List<String> aliases,
            FoodBasis basis,
            @Schema(nullable = true) String servingNote,
            @Schema(nullable = true) BigDecimal serveSize,
            BigDecimal kcal,
            @Schema(nullable = true) BigDecimal proteinG,
            @Schema(nullable = true) BigDecimal carbsG,
            @Schema(nullable = true) BigDecimal fatG,
            @Schema(nullable = true) BigDecimal sugarG,
            @Schema(nullable = true) BigDecimal fibreG,
            @Schema(nullable = true) BigDecimal alcoholStd,
            Provenance provenance,
            int useCount,
            @Schema(nullable = true) Instant lastUsedAt,
            long version) {}

    /**
     * One item of a meal template: a library food and a quantity, or a description with its own numbers.
     *
     * @param quantity for a library food, how much in its basis (grams, millilitres or a count)
     */
    public record MealItem(
            @Schema(nullable = true) UUID foodItemId,
            @NotBlank @Size(max = 200) String description,

            @Schema(nullable = true) @DecimalMin("0.01") @DecimalMax("100000")
            BigDecimal quantity,

            @Schema(nullable = true) @Size(max = 30) String unit,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("20000")
            BigDecimal kcal,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal proteinG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal carbsG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal fatG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal sugarG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal fibreG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("100")
            BigDecimal alcoholStd) {}

    /**
     * @param expectedVersion on a change, the {@code version} it was made from (FR-SYNC-05); null
     *     doesn't check
     */
    public record MealTemplateInput(
            @NotBlank @Size(max = 120) String name,
            @Schema(nullable = true) MealSlot mealSlot,
            @NotEmpty @Size(max = 30) List<@Valid @NotNull MealItem> items,
            @Schema(nullable = true) @Nullable Long expectedVersion) {}

    /** @param kcal the whole meal, worked out from its items */
    public record MealTemplateView(
            UUID id,
            String name,
            @Schema(nullable = true) MealSlot mealSlot,
            List<MealItem> items,
            BigDecimal kcal,
            int useCount,
            @Schema(nullable = true) Instant lastUsedAt,
            long version) {}

    /**
     * A habitual activity (FR-ACT-04).
     *
     * @param typicalActiveKcal per session, or per hour
     * @param expectedVersion on a change, the {@code version} it was made from (FR-SYNC-05); null
     *     doesn't check
     */
    public record ActivityItemInput(
            @NotBlank @Size(max = 120) String name,
            @Schema(nullable = true) @Size(max = 10) List<@NotBlank @Size(max = 60) String> aliases,

            @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,39}")
            String type,

            @NotNull ActivityBasis basis,
            @NotNull @DecimalMin("0") @DecimalMax("20000") BigDecimal typicalActiveKcal,

            @Schema(nullable = true) @DecimalMin("1") @DecimalMax("2880")
            BigDecimal typicalDurationMin,

            @Schema(nullable = true) @Nullable Long expectedVersion) {}

    /**
     * @param learnedFrom DEVICE when learned from the watch, CONFIRMED from estimates you confirmed, EDITED when typed in
     * @param samples how many observations the typical burn is the mean of
     */
    public record ActivityItemView(
            UUID id,
            String name,
            List<String> aliases,
            String type,
            ActivityBasis basis,
            BigDecimal typicalActiveKcal,
            @Schema(nullable = true) BigDecimal typicalDurationMin,
            LearnedFrom learnedFrom,
            int samples,
            int useCount,
            @Schema(nullable = true) Instant lastUsedAt,
            long version) {}

    /**
     * Logs a library food directly, with no AI call (FR-FOOD-09).
     *
     * @param quantity in the food's basis: grams, millilitres or a count; or, with a unit of "serve",
     *     a number of its standard serves (D76); one serve or serving when left out
     */
    public record LogFoodRequest(
            @Schema(nullable = true) LocalDate occurredOn,
            @Schema(nullable = true) LocalTime time,

            @Schema(nullable = true) @DecimalMin("0.01") @DecimalMax("100000")
            BigDecimal quantity,

            @Schema(nullable = true) @Size(max = 30) String unit,
            @Schema(nullable = true) MealSlot mealSlot) {}

    /**
     * A library food's entry on a day, for its chip's count (FR-FOOD-05, D76): the latest entry
     * logged from it that day.
     *
     * @param serves how many serves the entry is; null when it can't be counted in serves (a food
     *     measured by weight or volume with no serve, or an amount in another unit)
     */
    public record FoodOnDay(
            UUID foodItemId,
            UUID entryId,
            @Schema(nullable = true) BigDecimal serves,
            @Schema(nullable = true) BigDecimal quantity,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) BigDecimal kcal) {}

    public record FoodsOnDayResponse(LocalDate date, List<FoodOnDay> foods) {}

    public record LogMealRequest(
            @Schema(nullable = true) LocalDate occurredOn,
            @Schema(nullable = true) LocalTime time,
            @Schema(nullable = true) MealSlot mealSlot) {}

    /** @param durationMin for a per-hour activity, how long; its typical duration when left out */
    public record LogActivityRequest(
            @Schema(nullable = true) LocalDate occurredOn,
            @Schema(nullable = true) LocalTime time,

            @Schema(nullable = true) @DecimalMin("1") @DecimalMax("2880")
            BigDecimal durationMin) {}

    /** The one-tap chips, most used first (FR-FOOD-05). */
    public record ChipsResponse(
            List<FoodItemView> foods,
            List<MealTemplateView> meals,
            List<ActivityItemView> activities,
            List<MeasurementChip> measurements) {}

    /**
     * A measurement the user logs often, as a quick-entry chip on Log: logged by them at least
     * three times in the last 14 days, one number each time. A tap asks for today's number, with
     * the last one filled in.
     *
     * @param typeKey the measurement type, to log against
     * @param label its name, such as the type's own label
     * @param unit the unit it's stored in, and logged in
     * @param last the latest value, in {@code unit}
     * @param times how often it was logged in the window, for the order
     */
    public record MeasurementChip(
            String typeKey,
            String label,
            String unit,
            @Schema(nullable = true) BigDecimal last,
            int times) {}

    /**
     * Something logged often that isn't in the library yet, offered for saving (FR-FOOD-05).
     *
     * @param description the food's name, without the amount of any one entry
     * @param times how often it was logged in the last 60 days, in any amount
     * @param example the latest entry's numbers
     * @param food the latest entry worked out per 100 g, per 100 ml, per piece or per serving, to
     *     save as it is
     */
    public record FoodSuggestion(
            String description,
            int times,
            EntryInput example,
            @Schema(nullable = true) FoodItemInput food) {}

    /**
     * A logged food saved to the library (FR-FOOD-05).
     *
     * @param food the library food: new, or the one already saved under that name
     * @param created whether it was added now, rather than found already saved
     * @param linked how many logged entries of it, this one included, now point at it
     */
    public record FoodSavedFromEntry(FoodItemView food, boolean created, int linked) {}

    /** Foods logged together on several days, offered as a meal template. */
    public record MealSuggestion(
            List<String> descriptions,
            int times,
            @Schema(nullable = true) MealSlot mealSlot) {}

    public record SuggestionsResponse(List<FoodSuggestion> foods, List<MealSuggestion> meals) {}

    /**
     * An estimate you confirmed before, reused instead of asking Claude again (FR-FOOD-09).
     *
     * @param items the entries it logged, without dates
     */
    public record CacheMatch(UUID id, String phrase, List<EntryInput> items, int hits) {}

    public record FoodsResponse(List<FoodItemView> foods) {}

    public record MealsResponse(List<MealTemplateView> meals) {}

    public record ActivitiesResponse(List<ActivityItemView> activities) {}
}
