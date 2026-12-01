package app.relentless.stats.source;

import java.time.Instant;
import java.util.List;

/**
 * One day's food and activity entries one by one, for the breakdowns behind Today's energy figures
 * (FR-TRD-08). Deleted entries are left out; activities an override excludes are too (FR-HIST-04).
 *
 * @param food the food and drink, in the order eaten
 * @param activities the activities, in the order done
 */
public record DayItems(List<FoodItem> food, List<ActivityItem> activities) {

    public static final DayItems NONE = new DayItems(List.of(), List.of());

    public DayItems {
        food = food == null ? List.of() : List.copyOf(food);
        activities = activities == null ? List.of() : List.copyOf(activities);
    }

    /**
     * One food or drink entry.
     *
     * @param meal its meal slot, such as {@code BREAKFAST}
     */
    public record FoodItem(
            String description,
            String meal,
            Instant at,
            double kcal,
            Double proteinG,
            Double carbsG,
            Double fatG,
            Double alcoholStd) {}

    /**
     * One activity entry.
     *
     * @param source the entry's source, such as {@code HEALTH_CONNECT}, {@code WORKOUT} or {@code
     *     FORM}
     * @param type the activity type; {@code device_day} is the device's day total
     * @param kcal the active kcal it carries, or null (a watch workout's are in the day's total)
     * @param watchKcal for a gym session: the watch's own figure, or null
     * @param coachKcal for a gym session: the coach's estimate from the sets, or null
     * @param kcalSource for a gym session: which figure it carries ({@code WATCH}, {@code COACH},
     *     {@code LEARNED} or {@code DEFAULT}), or null
     */
    public record ActivityItem(
            String description,
            String source,
            String type,
            Instant at,
            Double kcal,
            Integer steps,
            Double durationMin,
            Double watchKcal,
            Double coachKcal,
            String kcalSource) {

        public boolean device() {
            return EntryTables.DEVICE.equals(source);
        }
    }
}
