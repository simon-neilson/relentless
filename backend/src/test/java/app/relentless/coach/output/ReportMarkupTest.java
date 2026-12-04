package app.relentless.coach.output;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The markers in coaching text, and the check that every figure is cited (FR-COACH-06). */
class ReportMarkupTest {

    private static final Set<String> STATS = Set.of("s1", "s2", "s3");
    private static final Set<String> CONTEXT = Set.of("nutrition", "goals_phases");

    @Test
    void aFigureFollowedByItsMarkerIsCited() {
        assertThat(ReportMarkup.uncitedFigures("Trend weight is down 0.6 kg {{stat:s1}} this week."))
                .isEmpty();
    }

    @Test
    void aFigureWithoutAMarkerIsReported() {
        assertThat(ReportMarkup.uncitedFigures("You ate 2,140 kcal {{stat:s1}} and burned about 2,700 kcal."))
                .singleElement()
                .asString()
                .contains("2,700 kcal");
    }

    @Test
    void eachFigureNeedsItsOwnMarker() {
        assertThat(ReportMarkup.uncitedFigures("Weight down 0.6 kg and waist down 0.8 cm {{stat:s2}}."))
                .singleElement()
                .asString()
                .contains("0.6 kg");
    }

    @Test
    void aRangeOrAPairIsCoveredByTheMarkerAfterIt() {
        assertThat(ReportMarkup.uncitedFigures("Aim for 1,950 to 2,100 kcal {{stat:s1}} today."))
                .isEmpty();
        assertThat(ReportMarkup.uncitedFigures("Volume 4,980 / 5,202 kg {{stat:s2}} so far."))
                .isEmpty();
        // A set is one result: reps at a load.
        assertThat(ReportMarkup.uncitedFigures("Most reps at load: **8 reps at 98.2 kg** {{stat:s1}}."))
                .isEmpty();
    }

    @Test
    void aFigureFromContextIsCitedWithItsSection() {
        assertThat(ReportMarkup.citationProblems(
                        "Protein 176 g {{stat:s3}}, over your floor of 160 g {{ctx:nutrition}}.",
                        STATS::contains,
                        CONTEXT::contains))
                .isEmpty();
    }

    @Test
    void datesTimesYearsAndLabelsAreNotFigures() {
        String text = "On Sunday 29 Nov 2026, at 6:30 am, week 3 of the block starts. Next check is 2026-12-06,"
                + " or 7 pm on 12/6. Call 000 if it's urgent, or Lifeline on 13 11 14. With type 2 diabetes,"
                + " stage 1 hypertension or a grade 2 sprain, ask your GP. Three weigh-ins give your 7-day trend.";

        assertThat(ReportMarkup.uncitedFigures(text)).isEmpty();
    }

    @Test
    void aStreakIsStillAFigure() {
        assertThat(ReportMarkup.uncitedFigures("That's a 5-day streak.")).hasSize(1);
    }

    @Test
    void headingsAndListNumbersAreNotFigures() {
        String text = "## 2 things for today\n1. Beat last week's Push.\n2. Keep dinner simple.";

        assertThat(ReportMarkup.uncitedFigures(text)).isEmpty();
    }

    @Test
    void aCitationOnlyCountsWithinItsSentence() {
        assertThat(ReportMarkup.uncitedFigures("Down 0.6 kg. That's the trend {{stat:s1}}."))
                .hasSize(1);
    }

    @Test
    void unknownStatsAndContextAreProblems() {
        assertThat(ReportMarkup.citationProblems(
                        "Down 0.6 kg {{stat:s9}} against 90 kg {{ctx:training}}.", STATS::contains, CONTEXT::contains))
                .hasSize(2)
                .anySatisfy(problem -> assertThat(problem).contains("s9"))
                .anySatisfy(problem -> assertThat(problem).contains("training"));
    }

    @Test
    void severalIdsCanBackOneFigure() {
        assertThat(ReportMarkup.citedStats("Net 540 kcal {{stat:s1, s2}}.")).containsExactly("s1", "s2");
    }

    @Test
    void chartsAreParsedFromTheirMarkers() {
        assertThat(ReportMarkup.charts("Intro.\n\n{{chart:body-energy from=2026-11-01 to=2026-11-28}}\n\nMore."))
                .containsExactly(new ReportMarkup.EmbeddedChart(
                        "body-energy", LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-28")));
    }

    @Test
    void aMissingChartIsAddedAfterTheFirstParagraph() {
        String text = "## The week\nA solid week.\n\n## Training\nFour sessions.";

        String withChart = ReportMarkup.ensureChart(
                text, "body-energy", LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-28"));

        assertThat(withChart)
                .isEqualTo("## The week\nA solid week.\n\n{{chart:body-energy from=2026-11-01 to=2026-11-28}}\n\n"
                        + "## Training\nFour sessions.");
    }

    @Test
    void aChartAlreadyThereIsLeftAlone() {
        String text = "Intro.\n\n{{chart:body-energy from=2026-11-08 to=2026-11-28}}";

        assertThat(ReportMarkup.ensureChart(
                        text, "body-energy", LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-28")))
                .isEqualTo(text);
    }

    @Test
    void theTitleIsTheFirstLineWithoutMarkup() {
        assertThat(CoachOutputStore.title("## Headline\nDown 0.6 kg {{stat:s1}}."))
                .isEqualTo("Headline");
        assertThat(CoachOutputStore.title("**Down 0.6 kg** {{stat:s1}} this week."))
                .isEqualTo("Down 0.6 kg this week.");
    }

    @Test
    void onlyPreviewButtonsTheRunCheckedAreKept() {
        String text =
                "Looking back longer would steady it.\n\n{{preview:bmr.windowDays=21}}\n{{preview:bmr.windowDays=2}}\nDone.";

        assertThat(ReportMarkup.keepPreviews(text, Set.of("{{preview:bmr.windowDays=21}}")))
                .isEqualTo("Looking back longer would steady it.\n\n{{preview:bmr.windowDays=21}}\nDone.");
        assertThat(ReportMarkup.uncitedFigures("{{preview:bmr.windowDays=21}}")).isEmpty();
    }
}
