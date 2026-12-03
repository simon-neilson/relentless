package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.stats.ExplainApi.BmrWeighIn;
import app.relentless.stats.ExplainApi.BmrWorking;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.StatsApi.BmrConfidence;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.assertj.core.api.SoftAssertions;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Show the working for resting burn (FR-TRD-06), read as each of a spread of made-up people would
 * read it: can they tell their resting burn, how sure it is, why it differs from their smoothed
 * weight, and what to do next?
 */
class RestingBurnExplainerTest {

    /** Every person's sheet, as plain text. Read it top to bottom when it changes. */
    private static final Path SNAPSHOT = Path.of("src/test/resources/stats/resting-burn-sheets.txt");

    /** The sheets as the code writes them now, kept after every run so they can be read and diffed. */
    private static final Path ACTUAL = Path.of("target/resting-burn-sheets.txt");

    private static final String REGENERATE = "./mvnw test -Dtest=RestingBurnExplainerTest -Dsnapshot.update=true";

    /**
     * The same people as the API sends them, one a line, kept beside the phone's and the web's tests so
     * each draws the sheet for every one of them. A copy in each, so a change here reruns their checks.
     */
    private static final List<Path> CLIENT_COPIES = List.of(
            Path.of("../mobile/test/fixtures/resting_burn_people.json"),
            Path.of("../web/src/test/restingBurnPeople.json"));

    private static final String HEADER = String.join(
            "\n",
            "The resting burn sheet (Show the working, FR-TRD-06) as each of a spread of made-up people reads it:",
            "the figure, why in two lines, anything about their weigh-ins, the one thing to do next, the equation,",
            "and then the full working behind a tap. Every figure is invented.",
            "",
            "Written by RestingBurnExplainerTest. After a change you meant, regenerate it from backend/:",
            "",
            "    " + REGENERATE,
            "",
            "");

    @Test
    void everySheetReadsAsTheSnapshotDoes() throws IOException {
        StringBuilder out = new StringBuilder(HEADER);
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            out.append("=== ").append(person.id()).append(" ===\n");
            out.append("Who: ").append(person.who()).append("\n\n");
            out.append(RestingBurnSheet.text(person.explanation())).append("\n\n");
        }
        String actual = out.toString();
        Files.createDirectories(ACTUAL.getParent());
        Files.writeString(ACTUAL, actual, StandardCharsets.UTF_8);
        if (Boolean.getBoolean("snapshot.update") || !Files.exists(SNAPSHOT)) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.writeString(SNAPSHOT, actual, StandardCharsets.UTF_8);
        }
        String expected = Files.readString(SNAPSHOT, StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertThat(actual)
                .withFailMessage(
                        "The resting burn sheet's wording or numbers changed. Read %s as each person would. If it's"
                                + " what you meant, regenerate the snapshot from backend/:%n%n    %s",
                        ACTUAL, REGENERATE)
                .isEqualTo(expected);
    }

    @Test
    void thePhoneAndTheWebDrawTheSamePeople() throws IOException {
        JsonMapper json = JsonMapper.builder().build();
        List<String> people = new ArrayList<>();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            ObjectNode entry = json.createObjectNode();
            entry.put("id", person.id());
            entry.put("who", person.who());
            entry.set("explanation", json.valueToTree(person.explanation()));
            people.add(json.writeValueAsString(entry));
        }
        String actual = "[\n" + String.join(",\n", people) + "\n]\n";
        for (Path copy : CLIENT_COPIES) {
            // A checkout of the backend alone has no clients to keep in step.
            Assumptions.assumeTrue(Files.isDirectory(copy.getParent().getParent()), "no client beside the backend");
            if (Boolean.getBoolean("snapshot.update") || !Files.exists(copy)) {
                Files.createDirectories(copy.getParent());
                Files.writeString(copy, actual, StandardCharsets.UTF_8);
            }
            assertThat(Files.readString(copy, StandardCharsets.UTF_8).replace("\r\n", "\n"))
                    .withFailMessage(
                            "%s no longer matches what the server sends for the made-up people. Regenerate it from"
                                    + " backend/, then update the phone's and the web's images:%n%n    %s",
                            copy, REGENERATE)
                    .isEqualTo(actual);
        }
    }

    // ---- The shape of the sheet, for everyone ----

    @Test
    void theSheetIsTheAnswerWhyInTwoShortLinesAndOneThingToDo() {
        SoftAssertions soft = new SoftAssertions();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            BmrWorking b = person.explanation().bmr();
            if (b == null) {
                continue;
            }
            soft.assertThat(b.why()).as("why, for %s", person.id()).hasSize(2);
            for (String line : b.why()) {
                soft.assertThat(line.length())
                        .as("a why line for %s: %s", person.id(), line)
                        .isLessThanOrEqualTo(120);
            }
            soft.assertThat(b.next()).as("next, for %s", person.id()).isNotBlank();
            soft.assertThat(b.next().length())
                    .as("next, for %s: %s", person.id(), b.next())
                    .isLessThanOrEqualTo(170);
            soft.assertThat(b.weighInNotes().size())
                    .as("notes up front, for %s", person.id())
                    .isLessThanOrEqualTo(2);
            for (String note : b.weighInNotes()) {
                soft.assertThat(note.length())
                        .as("a note for %s: %s", person.id(), note)
                        .isLessThanOrEqualTo(180);
            }
        }
        soft.assertAll();
    }

    /** The engine's words, which the sheet never uses (FR-TRD-06, Plain words). */
    private static final Pattern ENGINE_WORDS = Pattern.compile(
            "\\b(window|coverage|prior|band|held to|lambda|trend|reconstructed|backfill\\w*|evidence|blend\\w*|sum"
                    + "|observed|variance|sigma|raw|clamp\\w*|kalman|stored|implied|plausib\\w*|provenance|null|nan"
                    + "|infinity|none)\\b|[λβσρ]",
            Pattern.CASE_INSENSITIVE);

    /** A number written out raw: four digits with no comma, or more decimals than anyone weighs to. */
    private static final Pattern RAW_NUMBER = Pattern.compile("\\d{4,}|\\d\\.\\d{3,}");

    @Test
    void theSheetUsesEverydayWords() {
        SoftAssertions soft = new SoftAssertions();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            Explanation e = person.explanation();
            BmrWorking b = e.bmr();
            if (b == null || !b.fromWeighIns()) {
                continue;
            }
            for (String line : said(e)) {
                soft.assertThat(ENGINE_WORDS.matcher(line).find())
                        .as("an engine word, for %s: %s", person.id(), line)
                        .isFalse();
                soft.assertThat(RAW_NUMBER.matcher(line).find())
                        .as("a raw number, for %s: %s", person.id(), line)
                        .isFalse();
                soft.assertThat(line).as("for %s", person.id()).endsWith(".").doesNotContain("  ");
            }
        }
        soft.assertAll();
    }

    /** Every sentence the sheet says in words: the why, what to do, and the notes. */
    private static List<String> said(Explanation e) {
        BmrWorking b = e.bmr();
        List<String> lines = new ArrayList<>(b.why());
        lines.add(b.next());
        lines.addAll(e.notes());
        if (b.marginNote() != null) {
            lines.add(b.marginNote());
        }
        lines.add(e.summary());
        return lines;
    }

    @Test
    void theEquationAddsUpOnScreenForEveryone() {
        SoftAssertions soft = new SoftAssertions();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            BmrWorking b = person.explanation().bmr();
            if (b == null || b.observed() == null) {
                continue;
            }
            // Whole numbers, so no screen rounds them its own way...
            for (Double term : List.of(b.meanIntake(), b.observed(), b.meanActive(), b.impliedBalance())) {
                soft.assertThat(term).as("a whole number, for %s", person.id()).isEqualTo(Math.rint(term));
            }
            // ...that add up exactly: eaten − (resting + active) = weight change.
            soft.assertThat(b.meanIntake() - (b.observed() + b.meanActive()))
                    .as("the equation, for %s", person.id())
                    .isEqualTo(b.impliedBalance());
            // The weight change is the kilos as shown, worked through, so a calculator agrees with it.
            soft.assertThat(b.impliedBalance())
                    .as("the weight change a day, for %s", person.id())
                    .isCloseTo(b.kcalPerKg() * b.weightChange() / b.periodDays(), Offset.offset(0.5 + 1e-6));
        }
        soft.assertAll();
    }

    @Test
    void theSmoothedWeightIsNamedWheneverItDisagrees() {
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            Explanation e = person.explanation();
            BmrWorking b = e.bmr();
            if (b == null) {
                continue;
            }
            boolean named = e.notes().stream().anyMatch(note -> note.startsWith("Your smoothed weight"));
            assertThat(named)
                    .as("the smoothed weight note, for %s", person.id())
                    .isEqualTo(b.smoothedOff());
        }
    }

    // ---- Actual weigh-ins first ----

    @Test
    void thisWeeksWeighInsAreTrustedOverASmoothedWeightThatHasNotCaughtUp() {
        BmrWorking b = working("an old weigh-in, then this week's, looking back a week");

        // Only the weigh-ins in the days looked back over: the old one is out of it.
        assertThat(b.fromWeighIns()).isTrue();
        assertThat(b.weighIns())
                .hasSize(4)
                .allSatisfy(
                        weighIn -> assertThat(weighIn.date()).isAfterOrEqualTo(RestingBurnCases.TODAY.minusDays(6)));
        // Their own change, a little: not the rise the smoothed weight is still making towards them.
        assertThat(Math.abs(b.weightChange())).isLessThan(0.3);

        // Few and close together, so it's an early read with a wide margin, not a wrong one.
        assertThat(b.confidence()).isEqualTo(BmrConfidence.EARLY);
        assertThat(b.loose()).isTrue();
        assertThat(b.observedPlusMinus()).isGreaterThan(b.plusMinus());
        assertThat(b.why().get(0)).startsWith("Your 4 weigh-ins span only 6 days, and put it at ");
        assertThat(b.why().get(1)).startsWith("That's too wide to move it far from your starting figure yet: ");
        assertThat(Math.abs(b.estimate() - b.previous())).isLessThan(10);

        // And the smoothed weight is the one called out as behind.
        assertThat(b.smoothedOff()).isTrue();
        assertThat(b.weighInNotes())
                .singleElement()
                .asString()
                .startsWith("Your smoothed weight, now ")
                .contains("has been below every one of these weigh-ins")
                .endsWith("It's a slow average that hasn't caught up, so it isn't used here.");
        assertThat(b.next()).isEqualTo("To narrow it, look back over more than 7 days (in Calculations).");
    }

    @Test
    void anOldWeighInInsideTheDaysLookedBackOverIsStillAWeighIn() {
        Explanation e =
                RestingBurnPeople.named("an old weigh-in, then this week's").explanation();
        BmrWorking b = e.bmr();

        assertThat(b.weighIns()).hasSize(5);
        assertThat(b.periodDays()).isEqualTo(20);
        // The days the app filled in between them don't count: they were worked out from this figure.
        assertThat(b.daysLogged()).isEqualTo(6);
        assertThat(b.daysFilledLater()).isEqualTo(14);
        assertThat(b.why().get(0))
                .startsWith("6 of the 20 days between your weigh-ins were logged at the time, which puts it at ");
        // Said with the picture of the days, which shows how many there are of each.
        assertThat(b.dayNotes())
                .containsExactly(
                        "Days filled in later aren't counted: they're estimates, and some are worked out from this"
                                + " figure.",
                        "Days that aren't counted are taken to be like the ones that are, which widens the give or"
                                + " take.");
        assertThat(e.notes()).containsAll(b.dayNotes());
        assertThat(b.smoothedOff()).isTrue();
    }

    @Test
    void daysFilledInLaterAreNeverWhatItIsWorkedOutFrom() {
        BmrWorking b = working("days filled in later");

        assertThat(b.observed()).isNull();
        assertThat(b.daysLogged()).isZero();
        assertThat(b.daysFilledLater()).isEqualTo(12);
        assertThat(b.confidence()).isEqualTo(BmrConfidence.STARTING);
        assertThat(b.estimate()).isEqualTo(b.prior());
        // The weight change is still there to see: it's the eating that isn't.
        assertThat(b.impliedBalance()).isNotNull();
        assertThat(b.meanIntake()).isNull();
        assertThat(b.next()).isEqualTo("Log what you eat on the day from here on.");
    }

    // ---- Weigh-ins that are out ----

    @Test
    void aWeighInTypedWrongIsLeftOutAndNamed() {
        BmrWorking b = working("a weigh-in typed wrong");
        BmrWorking without = RestingBurnPeople.steadyTo(5)
                .weighIns(3, 0, 89.7, 89.6)
                .explain()
                .bmr();

        assertThat(b.weighInsLeftOut()).extracting(BmrWeighIn::kg).containsExactly(8.95);
        assertThat(b.weighIns()).extracting(BmrWeighIn::kg).doesNotContain(8.95);
        // The figure is what it would be had it never been typed.
        assertThat(b.estimate()).isCloseTo(without.estimate(), org.assertj.core.data.Offset.offset(1.0));
        assertThat(b.weighInNotes())
                .containsExactly(
                        "The weigh-in of 8.95 kg on 26 June is left out: it's too far from your others to be a weight.");
        assertThat(b.next()).isEqualTo("Correct or delete the weigh-in of 8.95 kg on 26 June.");
    }

    @Test
    void aStrayWeighInIsLeftOutAndNamed() {
        BmrWorking b = working("two digits swapped");

        assertThat(b.weighInsLeftOut()).extracting(BmrWeighIn::kg).containsExactly(98.7);
        assertThat(b.weighInNotes())
                .containsExactly(
                        "The weigh-in of 98.7 kg on 20 June is left out: it's 8.9 kg above the weigh-ins either side of"
                                + " it.");
        assertThat(b.next())
                .isEqualTo("Check the weigh-in of 98.7 kg on 20 June, and correct or delete it if it's wrong.");
        assertThat(b.why().get(1)).startsWith("That's in line with your figure: ");
    }

    @Test
    void theLatestWeighInOutOfLineIsTheThingToCheck() {
        BmrWorking b = working("today's weigh-in is 6 kg up");

        // It can't be left out until a weigh-in after it says so, so it's named instead.
        assertThat(b.weighInsLeftOut()).isEmpty();
        assertThat(b.weighInToCheck()).isEqualTo(new BmrWeighIn(RestingBurnCases.TODAY, 95.6));
        assertThat(b.why().get(1)).startsWith("That's a long way from your figure, so it counts for less: ");
        assertThat(b.next())
                .isEqualTo("Check the weigh-in of 95.6 kg on 30 June: it's 6.1 kg above the line through your others.");
        // The line through the weigh-ins is what's out here, so the smoothed weight isn't blamed.
        assertThat(b.smoothedOff()).isFalse();
        assertThat(Math.abs(b.estimate() - b.previous())).isLessThan(15);
    }

    @Test
    void whatTheDaysSayTooFarOutToBeRightHardlyMovesTheFigure() {
        BmrWorking b = working("a new scale");

        assertThat(b.held()).isTrue();
        assertThat(Math.abs(b.estimate() - b.previous())).isLessThan(10);
        assertThat(b.why().get(1)).startsWith("That's too far from your figure to be right, so it hardly counts: ");
        assertThat(b.weighInNotes())
                .containsExactly("Your weigh-ins rose 2.8 kg in 20 days, faster than body fat changes. Part is water,"
                        + " which reads as a lower resting burn, so these days count for less.");
        // A change that fast points at the weigh-ins, not the logging.
        assertThat(b.next())
                .isEqualTo("Check that your weigh-ins from 10 June to 30 June are right and from one scale. If so,"
                        + " there's nothing to do: water passes, and a real change brings your figure with it.");
        assertThat(b.smoothedOff()).isFalse();
    }

    @Test
    void aDietsFirstWeeksCountForLessAndTheSheetSaysWhy() {
        Explanation e = RestingBurnPeople.named("two weeks into a diet").explanation();
        BmrWorking b = e.bmr();

        // Nearly 3 kg down in a fortnight is more than fat alone goes, so part is water, and the sum
        // reads it as 2,929 kcal a day of resting burn. The margin says how little that can be
        // leaned on, the note says why, and the line itself stays plain.
        assertThat(b.why().get(0))
                .isEqualTo("Your weigh-ins and logged days from 16 June to 30 June put it at 2,929, give or take 650.");
        assertThat(b.why().get(1)).startsWith("That's too wide to move it far from your starting figure yet: ");
        assertThat(b.weighInNotes().getFirst())
                .isEqualTo("Your weigh-ins fell 2.9 kg in 14 days, faster than body fat changes. Part is water, which"
                        + " reads as a higher resting burn, so these days count for less.");
        assertThat(b.next())
                .isEqualTo("Keep weighing in and logging: the days count in full once the fast change is behind the"
                        + " days it looks back over.");
        // Counted on the weigh-ins' margin alone it was climbing 27 kcal a day.
        assertThat(b.estimate() - b.previous()).isBetween(0.0, 13.0);
        assertThat(e.formula())
                .contains(
                        "margin from a fast change = energy in a kilo × kg changed beyond 1% of your weight a week ÷ days");
        assertThat(e.worked())
                .contains("margin from a fast change = 7,700 × (2.87 − 1.89) kg ÷ 14 days = 541")
                .contains("margin = √(368² + 541²) = 654, shown as 650");
    }

    @Test
    void lightDaysLoggedAndTheRestSkippedArePutDownToTheLogging() {
        BmrWorking b = working("logs only the lighter days");

        // The weight held, so it isn't water: what's logged is too little for it.
        assertThat(b.weighInNotes()).isEmpty();
        assertThat(b.daysLogged()).isEqualTo(6);
        assertThat(b.observed()).isLessThan(b.previous() - 500);
        assertThat(Math.abs(b.estimate() - b.previous())).isLessThan(10);
        assertThat(b.next())
                .isEqualTo("The days you logged are too light for what your weight did. Log more of the days between"
                        + " your weigh-ins, the bigger ones too.");
    }

    // ---- How much there is to go on ----

    @Test
    void someoneNewHasAStartingFigureAndIsToldWhatChecksIt() {
        BmrWorking b = working("first weigh-in");

        assertThat(b.confidence()).isEqualTo(BmrConfidence.STARTING);
        assertThat(b.confidenceLabel()).isEqualTo("Starting figure");
        assertThat(b.estimate()).isEqualTo(b.prior());
        assertThat(b.why())
                .containsExactly(
                        "One weigh-in so far, and it takes two to see your weight change.",
                        "For now it's your starting figure, worked out from your height, weight, age and sex.");
        assertThat(b.next())
                .isEqualTo("To check it against your own data, weigh in again in a few days and log what you eat until"
                        + " then.");
    }

    @Test
    void aFewDaysInItIsAnEarlyReadThatMovesALittle() {
        BmrWorking three = working("three days in");
        assertThat(three.confidence()).isEqualTo(BmrConfidence.EARLY);
        assertThat(three.why().get(0)).startsWith("Your 2 weigh-ins are only 3 days apart, and put it at ");
        assertThat(three.next()).isEqualTo("Keep weighing in and logging: a longer run of weigh-ins narrows it.");

        BmrWorking ten = working("ten days in");
        assertThat(ten.confidence()).isEqualTo(BmrConfidence.EARLY);
        assertThat(ten.why().get(0)).startsWith("Your weigh-ins and logged days from 20 June to 30 June put it at ");
        assertThat(ten.why().get(1)).startsWith("It's moving there from your starting figure, a little each day: ");
        assertThat(ten.next()).isEqualTo("Keep weighing in and logging: it firms up as the days add up.");
    }

    @Test
    void backAfterALongGapTheFigureHoldsAndSaysWhatWouldTightenIt() {
        BmrWorking first = working("back after two months, first weigh-in");
        // One weigh-in in the days looked back over reaches to the one before the gap.
        assertThat(first.weighIns()).hasSize(2);
        assertThat(first.periodDays()).isEqualTo(70);
        assertThat(first.why().get(0)).startsWith("Only 1 of the 70 days between your weigh-ins is logged, which puts");
        // One day can't speak for seventy, and that's what holds the figure where it is.
        assertThat(first.why().get(1))
                .startsWith("That's too few logged days to move it far from where your earlier data put it: ");
        assertThat(Math.abs(first.estimate() - first.previous())).isLessThan(5);
        assertThat(first.next())
                .isEqualTo("Log your food on more days from here on: every logged day between your weigh-ins narrows"
                        + " it.");

        BmrWorking aWeekIn = working("back after two months, a week in");
        assertThat(aWeekIn.confidence()).isEqualTo(BmrConfidence.FIRM);
        assertThat(aWeekIn.why().get(0)).startsWith("Your 7 weigh-ins span only 6 days, and put it at ");
        // It says where a firm figure is coming from, when this week can't be it.
        assertThat(aWeekIn.why().get(1))
                .startsWith("That's too wide to move it far from where your earlier data put it: ");
        assertThat(aWeekIn.next()).isEqualTo("Keep weighing in and logging: a longer run of weigh-ins narrows it.");
    }

    @Test
    void nobodyIsAskedToLogWhenTheFigureIsFine() {
        for (String id : List.of("steady", "one day in three logged", "weekly weigh-ins")) {
            BmrWorking b = working(id);
            assertThat(b.confidence()).as(id).isEqualTo(BmrConfidence.FIRM);
            assertThat(b.next()).as(id).isEqualTo("Nothing to do: it keeps itself up to date as you weigh in and log.");
        }
        // Someone who only weighs in keeps a fair starting figure, and isn't told to log.
        assertThat(working("weighs in, never logs food").next()).startsWith("Nothing you need to do: ");
    }

    @Test
    void aPastDayIsToldAsThatDay() {
        BmrWorking b = working("steady, a past day");

        assertThat(b.periodTo()).isEqualTo(RestingBurnCases.TODAY.minusDays(5));
        assertThat(b.why().get(1)).startsWith("That's in line with your figure: that day it went from ");
    }

    // ---- Flags, and no figure ----

    @Test
    void aFigureOutsideTheExpectedRangeIsFlaggedNotCorrected() {
        Explanation e = RestingBurnPeople.named("logs only part of each day").explanation();
        BmrWorking b = e.bmr();

        assertThat(b.flag()).isEqualTo("Below the expected range");
        assertThat(b.estimate()).isLessThan(b.bandLow());
        assertThat(RestingBurnSheet.header(e, b)).endsWith("kcal a day · Below the expected range");
        assertThat(b.why().get(1))
                .startsWith("That's below the range expected for you (")
                .endsWith("which usually means food that wasn't logged.");
        assertThat(b.next()).isEqualTo("Check for days logged only in part, or activity counted twice.");
        assertThat(b.marginNote()).contains("It can't allow for food or activity logged wrong");

        BmrWorking above = working("far more eaten than the range allows");
        assertThat(above.flag()).isEqualTo("Above the expected range");
        assertThat(above.next()).isEqualTo("Check for food logged twice, or activity that wasn't logged.");
    }

    @Test
    void withNoFigureTheQuickestWayToOneIsNamed() {
        Explanation tooWide =
                RestingBurnPeople.named("no profile, three days in").explanation();
        assertThat(tooWide.value()).isNull();
        assertThat(tooWide.bmr().why().get(1))
                .isEqualTo("That's too wide to stand as your figure, and there's no starting figure to fall back on.");
        assertThat(tooWide.bmr().next())
                .isEqualTo("Add your height, date of birth and sex to your profile for a starting figure, or keep"
                        + " weighing in and logging until they pin it.");

        Explanation noWeight =
                RestingBurnPeople.named("logs food, never weighs in").explanation();
        assertThat(noWeight.value()).isNull();
        assertThat(noWeight.bmr().next())
                .isEqualTo("Weigh in: one weigh-in gives you a starting figure, and a second a few days later starts to"
                        + " check it.");

        Explanation nothing = RestingBurnPeople.named("nothing yet").explanation();
        assertThat(nothing.bmr()).isNull();
        assertThat(nothing.summary())
                .isEqualTo("There's no resting burn yet. It starts with your first weigh-in, which gives you a starting"
                        + " figure.");

        // Ten days of weigh-ins and logging pin a first figure with no profile at all.
        Explanation pinned = RestingBurnPeople.named("no profile, ten days in").explanation();
        assertThat(pinned.value()).isNotNull();
        assertThat(pinned.bmr().prior()).isNull();
    }

    @Test
    void theEarlierMethodStillExplainsItself() {
        BmrWorking b = working("the earlier method");

        assertThat(b.method()).isEqualTo("windowed");
        assertThat(b.fromWeighIns()).isFalse();
        // It works out no margin, so it claims none.
        assertThat(b.confidenceLabel()).isNull();
        assertThat(b.plusMinus()).isNull();
        assertThat(b.why()).hasSize(2);
        assertThat(b.next()).isNotBlank();
    }

    private static BmrWorking working(String id) {
        return RestingBurnPeople.named(id).explanation().bmr();
    }
}
