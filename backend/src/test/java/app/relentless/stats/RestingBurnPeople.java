package app.relentless.stats;

import static app.relentless.stats.RestingBurnCases.someone;

import app.relentless.stats.ExplainApi.Explanation;
import java.util.List;

/**
 * A spread of made-up people for the resting burn working: each is one situation the sheet has to
 * read well for, told the way that person would tell it. Every figure is invented.
 *
 * @param id a short name for the case
 * @param who what the person has done, in their own words
 * @param data their days and weigh-ins
 * @param daysAgo the day they're looking at: 0 is today
 */
record RestingBurnPeople(String id, String who, RestingBurnCases data, int daysAgo) {

    Explanation explanation() {
        return data.explain(daysAgo);
    }

    /** The few words under their figure on Today and Trends; null with none. */
    String note() {
        return data.note(daysAgo);
    }

    static RestingBurnPeople named(String id) {
        return all().stream()
                .filter(person -> person.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    static List<RestingBurnPeople> all() {
        return List.of(
                today("steady", "I've logged everything I eat and weighed in every morning for two months.", steady()),
                new RestingBurnPeople(
                        "steady, a past day", "The same, looking at the sheet for a day last week.", steady(), 5),
                today(
                        "an old weigh-in, then this week's",
                        "I weighed in three weeks ago, then nothing until this week, when I've weighed in four times and"
                                + " logged my food. The app filled in the days in between for me. My weight trend still"
                                + " shows about what I weighed three weeks ago.",
                        stale()),
                today(
                        "an old weigh-in, then this week's, looking back a week",
                        "The same, but I've set resting burn to look back over 7 days.",
                        stale().set("bmr.windowDays", 7)),
                today(
                        "nothing yet",
                        "I've just set up my profile. I haven't logged anything.",
                        someone().withProfile()),
                today(
                        "first weigh-in",
                        "I joined today. I've weighed in once and logged breakfast.",
                        someone().withProfile().openToday(600, 100).weighIn(0, 82.4)),
                today(
                        "three days in",
                        "I joined three days ago. I've logged what I ate each day and weighed in twice.",
                        someone()
                                .withProfile()
                                .logged(3, 1, 2300, 400)
                                .openToday(600, 100)
                                .weighIn(3, 82.4)
                                .weighIn(0, 82.1)),
                today(
                        "ten days in",
                        "I joined ten days ago. I've logged everything and weighed in every day.",
                        someone()
                                .withProfile()
                                .logged(10, 1, 2300, 400)
                                .openToday(600, 100)
                                .weighIns(10, 0, 82.4, 81.9)),
                today(
                        "back after two months, first weigh-in",
                        "I used the app for four months, stopped for two, and weighed in again this morning.",
                        backAfterGap(false)),
                today(
                        "back after two months, a week in",
                        "I used the app for four months, stopped for two, and have been logging and weighing in again for"
                                + " a week.",
                        backAfterGap(true)),
                today(
                        "a weigh-in typed wrong",
                        "I log and weigh in every day. Four days ago I typed 8.95 instead of 89.5.",
                        steadyTo(5).weighIn(4, 8.95).weighIns(3, 0, 89.7, 89.6)),
                today(
                        "two digits swapped",
                        "I log and weigh in every day. Ten days ago I typed 98.7 instead of 89.7.",
                        steadyTo(11).weighIn(10, 98.7).weighIns(9, 0, 89.8, 89.6)),
                today(
                        "today's weigh-in is 6 kg up",
                        "I log and weigh in most days. This morning the scale said 6 kg more than usual.",
                        someone()
                                .withProfile()
                                .logged(60, 1, 2500, 450)
                                .openToday(500, 50)
                                .weighIns(60, 3, 90.5, 89.6)
                                .weighIn(0, 95.6)),
                today(
                        "a new scale",
                        "I log and weigh in every day. Five days ago I bought a new scale, and it reads about 3 kg"
                                + " heavier.",
                        steadyTo(5).weighIns(4, 0, 92.7, 92.6)),
                today(
                        "an old weigh-in inside the days looked back over",
                        "I weighed in every day until about three weeks ago, once more 18 days ago, and every day this"
                                + " week. This week's weigh-ins are nearly 5 kg higher than the one 18 days ago. I've logged"
                                + " my food throughout.",
                        someone()
                                .withProfile()
                                .logged(40, 1, 2600, 500)
                                .openToday(700, 120)
                                .weighIns(40, 25, 85.2, 85.0)
                                .weighIn(18, 85.0)
                                .weighIns(6, 0, 89.6, 89.8)),
                today(
                        "days filled in later",
                        "I've weighed in every day for two weeks but never logged food on the day. Yesterday I had the"
                                + " app fill in the days I'd missed.",
                        someone()
                                .withProfile()
                                .filledLater(12, 1, 2400, 450)
                                .openToday(500, 50)
                                .weighIns(12, 0, 90.2, 89.8)),
                today(
                        "few days logged",
                        "I weigh in every day. I logged my food carefully until three weeks ago, then only the last three"
                                + " days.",
                        someone()
                                .withProfile()
                                .logged(60, 22, 2500, 450)
                                .logged(3, 1, 2500, 450)
                                .openToday(500, 50)
                                .weighIns(60, 0, 90.5, 89.6)),
                today(
                        "one day in three logged",
                        "I weigh in most days and log my food about one day in three.",
                        thirds()),
                today(
                        "logs only the lighter days",
                        "I weigh in every day and my weight has been steady. I logged everything until three weeks ago."
                                + " Since then I've logged about one day in three, on the days I ate well.",
                        lighterDays()),
                today(
                        "no weigh-ins lately",
                        "I log my food every day. I weighed in daily for a month, but not for the last four weeks.",
                        someone()
                                .withProfile()
                                .logged(60, 1, 2500, 450)
                                .openToday(500, 50)
                                .weighIns(60, 30, 90.5, 89.6)),
                today(
                        "weighs in, never logs food",
                        "I weigh in every morning. I don't log what I eat.",
                        someone().withProfile().openToday(0, 300).weighIns(40, 0, 78.0, 77.2)),
                today(
                        "logs food, never weighs in",
                        "I log everything I eat. I've never weighed in.",
                        someone().withProfile().logged(20, 1, 2300, 400).openToday(600, 100)),
                today(
                        "a starting figure set by hand",
                        "I set my own starting resting burn in Calculations. I haven't logged anything else.",
                        someone().set("bmr.startKcal", 2100).openToday(500, 50)),
                today(
                        "weekly weigh-ins",
                        "I log my food every day and weigh in once a week, on the same morning. I'm slowly losing"
                                + " weight.",
                        weekly()),
                today(
                        "two weeks into a diet",
                        "I started a diet two weeks ago. I log everything and weigh in daily, and I've lost nearly 3 kg"
                                + " already.",
                        someone()
                                .withProfile()
                                .logged(14, 1, 1700, 350)
                                .openToday(400, 100)
                                .weighIns(14, 0, 96.0, 93.2)),
                today(
                        "a first week with the scale climbing",
                        "I started a week ago. I log everything and weigh in every morning, and the scale has gone up"
                                + " nearly 2 kg.",
                        someone()
                                .withProfile()
                                .logged(6, 1, 2400, 600)
                                .openToday(600, 100)
                                .weighIns(6, 0, 90.5, 92.2)),
                today(
                        "a month in",
                        "I've logged and weighed in daily for a month.",
                        someone()
                                .withProfile()
                                .logged(30, 1, 2400, 400)
                                .openToday(500, 50)
                                .weighIns(30, 0, 84.0, 83.4)),
                today(
                        "a month in, looking back a week",
                        "I've logged and weighed in daily for a month. I've set resting burn to look back over 7 days.",
                        someone()
                                .withProfile()
                                .set("bmr.windowDays", 7)
                                .logged(30, 1, 2400, 400)
                                .openToday(500, 50)
                                .weighIns(30, 0, 84.0, 83.4)),
                today(
                        "logs only part of each day",
                        "I weigh in every day. I log breakfast and lunch but rarely dinner or snacks, and my weight has"
                                + " been steady for three months.",
                        someone()
                                .withProfile()
                                .logged(90, 1, 1200, 600)
                                .openToday(500, 50)
                                .weighIns(90, 0, 90.0, 90.0)),
                today(
                        "far more eaten than the range allows",
                        "I log everything and weigh in daily. I eat a lot and my weight has been steady for three months."
                                + " I train hard but my watch doesn't record it.",
                        someone()
                                .withProfile()
                                .logged(90, 1, 3900, 300)
                                .openToday(900, 50)
                                .weighIns(90, 0, 80.0, 80.0)),
                today(
                        "no profile, ten days in",
                        "I never filled in my height, date of birth or sex. I've logged everything and weighed in daily"
                                + " for ten days.",
                        someone().logged(10, 1, 2300, 400).openToday(600, 100).weighIns(10, 0, 82.4, 81.9)),
                today(
                        "no profile, three days in",
                        "I never filled in my height, date of birth or sex. I've logged for three days and weighed in"
                                + " twice.",
                        someone()
                                .logged(3, 1, 2300, 400)
                                .openToday(600, 100)
                                .weighIn(3, 82.4)
                                .weighIn(0, 82.1)),
                today(
                        "no profile, logs only breakfast",
                        "I never filled in my height, date of birth or sex. I ride for a living and my watch records"
                                + " it. I weigh in every day but only log breakfast, and my weight has been steady for two"
                                + " months.",
                        someone().logged(60, 1, 400, 1100).openToday(400, 100).weighIns(60, 0, 78.0, 78.0)),
                today(
                        "no profile, only food",
                        "I never filled in my profile. I've logged my food for five days and haven't weighed in.",
                        someone().logged(5, 1, 2000, 0).openToday(500, 0)),
                today(
                        "the earlier method",
                        "I've logged everything and weighed in daily for two months. In Calculations I chose the"
                                + " earlier resting burn method.",
                        steady().set("bmr.method", "windowed")));
    }

    private static RestingBurnPeople today(String id, String who, RestingBurnCases data) {
        return new RestingBurnPeople(id, who, data, 0);
    }

    private static RestingBurnCases steady() {
        return someone()
                .withProfile()
                .logged(60, 1, 2500, 450)
                .openToday(500, 50)
                .weighIns(60, 0, 90.5, 89.6);
    }

    /** Steady and well logged, with a weigh-in every day up to {@code last} days ago. */
    static RestingBurnCases steadyTo(int last) {
        double end = 89.6 + 0.9 * last / 60;
        return someone()
                .withProfile()
                .logged(60, 1, 2500, 450)
                .openToday(500, 50)
                .weighIns(60, last, 90.5, end);
    }

    /** An old weigh-in still holding the weight trend down, days filled in later, then a few real ones. */
    private static RestingBurnCases stale() {
        return someone()
                .withProfile()
                .weighIn(20, 88.0)
                .filledLater(20, 7, 2500, 400)
                .logged(6, 1, 2600, 500)
                .openToday(700, 120)
                .weighIn(6, 89.6)
                .weighIn(4, 89.9)
                .weighIn(2, 89.7)
                .weighIn(0, 89.8);
    }

    /** Logs every third day; weighs in every day. */
    private static RestingBurnCases thirds() {
        RestingBurnCases person = someone().withProfile().openToday(500, 50).weighIns(60, 0, 75.0, 74.2);
        for (int ago = 60; ago >= 1; ago -= 3) {
            person.logged(ago, ago, 2050, 300);
        }
        return person;
    }

    /** Well logged, then only the lighter days: one in three, with much less eaten than usual. */
    private static RestingBurnCases lighterDays() {
        RestingBurnCases person = someone()
                .withProfile()
                .logged(80, 22, 2500, 450)
                .openToday(400, 50)
                .weighIns(80, 0, 90.4, 89.6);
        for (int ago = 21; ago >= 1; ago -= 3) {
            person.logged(ago, ago, 1500, 450);
        }
        return person;
    }

    private static RestingBurnCases weekly() {
        RestingBurnCases person =
                someone().withProfile().logged(70, 1, 2200, 350).openToday(600, 100);
        double[] kg = {70.4, 70.1, 70.3, 69.8, 69.9, 69.5, 69.6, 69.2, 69.3, 68.9, 69.0};
        for (int week = 0; week < kg.length; week++) {
            person.weighIn(70 - 7 * week, kg[week]);
        }
        return person;
    }

    /** Four months logged, two months away, then back. */
    private static RestingBurnCases backAfterGap(boolean aWeekBack) {
        RestingBurnCases person =
                someone().withProfile().logged(190, 70, 2400, 450).weighIns(190, 70, 93.0, 90.0);
        if (aWeekBack) {
            return person.logged(6, 1, 2700, 300).openToday(500, 50).weighIns(6, 0, 91.6, 91.7);
        }
        return person.openToday(500, 50).weighIn(0, 91.6);
    }
}
