package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.stats.ExplainApi.BmrDayKind;
import app.relentless.stats.ExplainApi.BmrEquation;
import app.relentless.stats.ExplainApi.BmrScaleRole;
import app.relentless.stats.ExplainApi.BmrScaleRow;
import app.relentless.stats.ExplainApi.BmrWeighIn;
import app.relentless.stats.ExplainApi.BmrWorking;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.ExplainApi.SettingUsed;
import app.relentless.stats.StatsApi.BmrConfidence;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.assertj.core.api.SoftAssertions;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Show the working for resting burn (FR-TRD-06), read as each of a spread of made-up people would
 * read it: can they tell their resting burn, how sure it is, why it differs from their weight
 * trend, and what to do next?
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
            "the figure and how sure it is, why in two lines, the one thing to do next, anything else to know, then",
            "each picture as a line with its words, and the full working behind a tap. Every figure is invented.",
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
            soft.assertThat(b.about()).as("what it is, for %s", person.id()).isNotBlank();
            soft.assertThat(b.why()).as("why, for %s", person.id()).hasSize(2);
            for (String line : b.why()) {
                soft.assertThat(line.length())
                        .as("a why line for %s: %s", person.id(), line)
                        .isLessThanOrEqualTo(150);
            }
            soft.assertThat(b.next()).as("next, for %s", person.id()).isNotBlank();
            soft.assertThat(b.next().length())
                    .as("next, for %s: %s", person.id(), b.next())
                    .isLessThanOrEqualTo(170);
            soft.assertThat(b.notes().size())
                    .as("notes up front, for %s", person.id())
                    .isLessThanOrEqualTo(2);
            for (String note : b.notes()) {
                soft.assertThat(note.length())
                        .as("a note for %s: %s", person.id(), note)
                        .isLessThanOrEqualTo(215);
            }
        }
        soft.assertAll();
    }

    /**
     * Words the sheet never uses (FR-TRD-06, Plain words): the engine's, and the ones a first round of
     * readers couldn't follow. The trend is always the "weight trend", the app's own name for it.
     */
    private static final Pattern BANNED_WORDS = Pattern.compile(
            "\\b(window|coverage|prior|band|held to|lambda|reconstructed|backfill\\w*|evidence|blend\\w*|sum"
                    + "|observed|variance|sigma|raw|clamp\\w*|kalman|stored|implied|plausib\\w*|provenance|null|nan"
                    + "|infinity|none|smoothed|margin|your figure|share|burnt)\\b|[λβσρ]",
            Pattern.CASE_INSENSITIVE);

    /** A number written out raw: four digits with no comma, or more decimals than anyone weighs to. */
    private static final Pattern RAW_NUMBER = Pattern.compile("\\d{4,}|\\d\\.\\d{3,}");

    @Test
    void theSheetUsesEverydayWords() {
        SoftAssertions soft = new SoftAssertions();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            Explanation e = person.explanation();
            if (!e.bmr().fromWeighIns()) {
                continue;
            }
            for (String line : said(e)) {
                soft.assertThat(BANNED_WORDS.matcher(line).find())
                        .as("a word the sheet doesn't use, for %s: %s", person.id(), line)
                        .isFalse();
                soft.assertThat(RAW_NUMBER.matcher(line).find())
                        .as("a raw number, for %s: %s", person.id(), line)
                        .isFalse();
                soft.assertThat(line).as("for %s", person.id()).endsWith(".").doesNotContain("  ");
                if (line.contains("trend")) {
                    soft.assertThat(line).as("for %s", person.id()).contains("weight trend");
                }
            }
        }
        soft.assertAll();
    }

    /** Every sentence the sheet says in words: the why, what to do, the notes, and what goes with each picture. */
    private static List<String> said(Explanation e) {
        BmrWorking b = e.bmr();
        List<String> lines = new ArrayList<>(b.why());
        lines.add(b.about());
        lines.add(b.next());
        lines.addAll(e.notes());
        lines.add(b.equation().caption());
        for (String line : new String[] {
            b.equation().weightLine(), b.weighInsNote(), b.movedNote(), b.giveOrTakeNote(), b.historyNote()
        }) {
            if (line != null) {
                lines.add(line);
            }
        }
        lines.add(e.summary());
        return lines;
    }

    /** Engine words and fields that never reach the coach: it's handed the sheet, not the working behind it. */
    private static final Pattern NOT_FOR_THE_COACH = Pattern.compile(
            "\\b(null|coverage|provenance\\w*|prior\\w*|held|window\\w*|smoothed|margin|sum|observed|paramsHash)\\b",
            Pattern.CASE_INSENSITIVE);

    @Test
    void theCoachReadsTheSheetThePersonDoes() {
        JsonMapper json = JsonMapper.builder().build();
        SoftAssertions soft = new SoftAssertions();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            Explanation e = person.explanation();
            BmrWorking b = e.bmr();
            Map<String, Object> sheet = RestingBurnForCoach.sheet(e);
            // The same top line, the same two lines of why, the same notes and the same thing to do.
            soft.assertThat(sheet.get("headline"))
                    .as("the headline, for %s", person.id())
                    .isEqualTo(RestingBurnSheet.header(e, b));
            soft.assertThat(sheet.get("why")).as("why, for %s", person.id()).isEqualTo(b.why());
            soft.assertThat(sheet.get("next")).as("next, for %s", person.id()).isEqualTo(b.next());
            soft.assertThat(sheet.getOrDefault("notes", List.of()))
                    .as("notes, for %s", person.id())
                    .isEqualTo(b.notes());
            // Whole kcal, as the sheet shows it, and nothing beside a flagged figure to call it sure.
            if (e.value() != null) {
                soft.assertThat(String.valueOf(sheet.get("restingBurn")))
                        .as("the figure, for %s", person.id())
                        .isEqualTo(Fmt.kcal(e.value()).replace(",", ""));
            }
            if (b.flag() != null) {
                soft.assertThat(sheet).as("for %s", person.id()).doesNotContainKeys("howSure", "giveOrTake");
            }
            // Nothing blank to explain, and none of the engine's own words or fields.
            String text = json.writeValueAsString(sheet);
            if (b.fromWeighIns()) {
                soft.assertThat(NOT_FOR_THE_COACH
                                .matcher(text)
                                .results()
                                .map(found -> found.group())
                                .toList())
                        .as("the engine's words, for %s", person.id())
                        .isEmpty();
            }
        }
        soft.assertAll();
    }

    @Test
    void theEquationAddsUpOnScreenForEveryone() {
        SoftAssertions soft = new SoftAssertions();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            BmrWorking b = person.explanation().bmr();
            BmrEquation equation = b.equation();
            if (equation.resting() == null) {
                continue;
            }
            // Whole numbers, so no screen rounds them its own way...
            for (Double term :
                    List.of(equation.eaten(), equation.resting(), equation.active(), equation.weightChange())) {
                soft.assertThat(term).as("a whole number, for %s", person.id()).isEqualTo(Math.rint(term));
            }
            // ...that add up exactly: eaten − (resting + active) = weight change.
            soft.assertThat(equation.eaten() - (equation.resting() + equation.active()))
                    .as("the equation, for %s", person.id())
                    .isEqualTo(equation.weightChange());
            // The weight change is the kilos as shown, worked through, so a calculator agrees with it.
            soft.assertThat(equation.weightChange())
                    .as("the weight change a day, for %s", person.id())
                    .isCloseTo(b.kcalPerKg() * b.weightChange() / b.periodDays(), Offset.offset(0.5 + 1e-6));
        }
        soft.assertAll();
    }

    /**
     * Two numbers on the sheet are both a resting burn: the day's, and what one stretch of days comes
     * to on its own. Wherever the second appears it's named as the days' own, and the sheet says
     * which of the two the app goes by, so nobody has to guess which is theirs.
     */
    @Test
    void whatTheDaysSayIsNeverTakenForTheDaysRestingBurn() {
        SoftAssertions soft = new SoftAssertions();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            Explanation e = person.explanation();
            BmrWorking b = e.bmr();
            BmrEquation equation = b.equation();
            if (!b.fromWeighIns() || equation.resting() == null) {
                continue;
            }
            String days = Fmt.kcal(equation.resting());
            soft.assertThat(equation.restingLabel())
                    .as("the tile's label, for %s", person.id())
                    .matches("resting, th(is day|ese \\d+ days) alone");
            soft.assertThat(equation.caption())
                    .as("the caption, for %s", person.id())
                    .contains(" alone that's " + days);
            if (e.value() != null && !days.equals(Fmt.kcal(e.value()))) {
                soft.assertThat(equation.caption())
                        .as("the caption, for %s", person.id())
                        .contains("The app goes by your resting burn, " + Fmt.kcal(e.value()) + ", ");
            }
            // The picture's rows carry the same two numbers under the same names. Only an answer below
            // zero with no figure beside it has no picture: one impossible number says nothing there.
            if (b.scale().isEmpty()) {
                soft.assertThat(e.value()).as("no picture, for %s", person.id()).isNull();
                soft.assertThat(equation.resting())
                        .as("no picture, for %s", person.id())
                        .isNegative();
            } else {
                BmrScaleRow own = row(b, BmrScaleRole.DAYS);
                soft.assertThat(own.value())
                        .as("the days' row, for %s", person.id())
                        .isEqualTo(equation.resting());
                soft.assertThat(own.label())
                        .as("the days' row, for %s", person.id())
                        .endsWith(" on their own");
                if (e.value() != null) {
                    soft.assertThat(row(b, BmrScaleRole.FIGURE).value())
                            .as("the figure's row, for %s", person.id())
                            .isEqualTo(e.value());
                }
            }
            // And the why quotes what the days say with the same words, unless the figure is flagged.
            if (b.flag() == null) {
                soft.assertThat(b.why().get(0))
                        .as("the first line, for %s", person.id())
                        .contains(" it at " + days + " on their own");
            }
        }
        soft.assertAll();
    }

    private static BmrScaleRow row(BmrWorking b, BmrScaleRole role) {
        return b.scale().stream().filter(r -> r.role() == role).findFirst().orElseThrow();
    }

    /** The words beside the figure never say more than the sentences under them do. */
    @Test
    void theLabelMatchesTheSentences() {
        SoftAssertions soft = new SoftAssertions();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            Explanation e = person.explanation();
            BmrWorking b = e.bmr();
            String id = person.id();
            String second = b.why().get(1);
            if (b.flag() != null) {
                // A flagged figure claims nothing else: no confidence, and no give or take anywhere.
                soft.assertThat(b.confidence()).as(id).isNull();
                soft.assertThat(b.confidenceLabel()).as(id).isEqualTo(b.flag());
                soft.assertThat(b.plusMinus()).as(id).isNull();
                soft.assertThat(b.giveOrTakeNote()).as(id).isNull();
                soft.assertThat(b.scale())
                        .as(id)
                        .allSatisfy(r -> assertThat(r.plusMinus()).isNull());
                continue;
            }
            if (second.startsWith("For now it's")) {
                soft.assertThat(b.confidenceLabel()).as(id).isEqualTo("Rough estimate");
            }
            if (b.confidenceLabel() != null && b.confidenceLabel().startsWith("Last checked ")) {
                // Nothing in the days it looks back over could check it, and the sheet says since when.
                soft.assertThat(second).as(id).startsWith("So it stays at ").contains(" up to ");
            }
            if ("Rough estimate".equals(b.confidenceLabel())) {
                soft.assertThat(b.confidence()).as(id).isEqualTo(BmrConfidence.STARTING);
                soft.assertThat(second)
                        .as(id)
                        .doesNotContain("left it")
                        .doesNotContain("logged days before")
                        .doesNotContain("logged days up to");
            }
            // A clock stands in for the bars only where the label says when it was last checked.
            soft.assertThat(b.lastChecked() != null)
                    .as("last checked, for %s", id)
                    .isEqualTo(
                            b.confidenceLabel() != null && b.confidenceLabel().startsWith("Last checked "));
            if (e.value() == null) {
                soft.assertThat(b.confidenceLabel()).as(id).isNull();
                soft.assertThat(b.plusMinus()).as(id).isNull();
            }
        }
        soft.assertAll();
    }

    /**
     * Today and Trends say under the figure what its sheet says beside it, in the same words, and say
     * nothing where there's nothing to qualify.
     */
    @Test
    void theFewWordsUnderTheFigureElsewhereAreTheSheetsOwnLabel() {
        SoftAssertions soft = new SoftAssertions();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            Explanation e = person.explanation();
            BmrWorking b = e.bmr();
            String id = person.id();
            if (e.value() == null || "Firm".equals(b.confidenceLabel())) {
                soft.assertThat(person.note()).as(id).isNull();
            } else if (b.confidenceLabel() != null) {
                soft.assertThat(person.note()).as(id).isEqualTo(b.confidenceLabel());
            } else {
                // A method with no such labels says only what it's leaning on, or that it was held.
                soft.assertThat(person.note())
                        .as(id)
                        .isIn(null, "Leaning on your starting figure", "Held to the range expected");
            }
        }
        soft.assertAll();
        assertThat(RestingBurnPeople.named("back after two months, first weigh-in")
                        .note())
                .isEqualTo("Last checked 21 April");
        assertThat(RestingBurnPeople.named("logs only part of each day").note()).isEqualTo("Looks too low");
        assertThat(RestingBurnPeople.named("first weigh-in").note()).isEqualTo("Rough estimate");
        assertThat(RestingBurnPeople.named("ten days in").note()).isEqualTo("Early read");
        assertThat(RestingBurnPeople.named("steady").note()).isNull();
    }

    @Test
    void theWeightTrendIsCalledOutWheneverItDisagreesAndItIsTheOneBehind() {
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            Explanation e = person.explanation();
            BmrWorking b = e.bmr();
            List<String> about = e.notes().stream()
                    .filter(note -> note.startsWith("Your weight trend"))
                    .toList();
            assertThat(!about.isEmpty())
                    .as("the weight trend's note, for %s", person.id())
                    .isEqualTo(b.trendOff());
            assertThat(about)
                    .as(person.id())
                    .allSatisfy(note -> assertThat(note)
                            .contains("It's the trend that's behind, not the weigh-ins")
                            .endsWith("so it isn't used here."));
            // And wherever there's a line through the weigh-ins, the picture says it's what's read.
            if (b.fromWeighIns() && !b.segments().isEmpty()) {
                assertThat(b.weighInsNote()).as(person.id()).endsWith("not from your weight trend.");
            }
        }
    }

    @Test
    void theUsualLookBackIsTheDefault() {
        assertThat(RestingBurnNext.USUAL_LOOK_BACK)
                .isEqualTo(StepsKcalTest.params().bmrWindowDays());
    }

    // ---- Actual weigh-ins first ----

    @Test
    void thisWeeksWeighInsAreTrustedOverAnOldOneAndATrendThatHasNotCaughtUp() {
        Explanation e =
                RestingBurnPeople.named("an old weigh-in, then this week's").explanation();
        BmrWorking b = e.bmr();

        // The weight change is read from this week's weigh-ins alone: the old one is drawn, and not used.
        assertThat(b.fromWeighIns()).isTrue();
        assertThat(b.weighIns())
                .hasSize(4)
                .allSatisfy(
                        weighIn -> assertThat(weighIn.date()).isAfterOrEqualTo(RestingBurnCases.TODAY.minusDays(6)));
        assertThat(b.weighInsApart()).containsExactly(new BmrWeighIn(RestingBurnCases.TODAY.minusDays(20), 88.0));
        assertThat(b.periodFrom()).isEqualTo(RestingBurnCases.TODAY.minusDays(6));
        // Their own change, a little: not the rise the trend is still making towards them.
        assertThat(Math.abs(b.weightChange())).isLessThan(0.3);

        // Few and close together, so what they say is rough, not wrong: it's given, with how rough.
        assertThat(b.why())
                .containsExactly(
                        "The 6 days between your weigh-ins on 24 and 30 June put it at 1,946 on their own, give or take"
                                + " 810.",
                        "Over only 6 days that's too rough to move it far from the usual figure for your height, weight,"
                                + " age and sex: today it went from 1,824 to 1,828.");
        assertThat(b.confidenceLabel()).isEqualTo("Rough estimate");
        assertThat(row(b, BmrScaleRole.DAYS).plusMinus()).isGreaterThan(b.plusMinus());

        // The old weigh-in and the trend are each said to be what's out, in that order.
        assertThat(b.notes()).hasSize(2);
        // The days after it are the app's own estimates, and the note says so: logging more wouldn't change it.
        assertThat(b.notes().get(0))
                .isEqualTo(
                        "Your weigh-in of 88.0 kg on 10 June isn't used: the days after it were filled in later, which"
                                + " is an estimate, so the weight change is read from 24 June.");
        // Which side it's on, and not by how much: an average gap never matches the one the picture shows.
        assertThat(b.notes().get(1))
                .isEqualTo("Your weight trend, now 88.6 kg, is below every one of these weigh-ins. It's the trend"
                        + " that's behind, not the weigh-ins: it's an average that still leans on older ones, so it"
                        + " isn't used here.");
        assertThat(b.trendOff()).isTrue();
        // The picture says which of the two numbers the app goes by, and what else that one counts.
        assertThat(b.equation().heading()).isEqualTo("An average day, 24 to 29 June");
        assertThat(b.equation().caption())
                .endsWith("On these 6 days alone that's 1,946, give or take 810. The app goes by your resting burn,"
                        + " 1,828, which counts the usual figure for your height, weight, age and sex too.");
        assertThat(b.movedNote())
                .isEqualTo(
                        "Today it moved 3.6% of the way from yesterday's figure to what these days say. A weight change"
                                + " over 6 days is still rough, since one weigh-in can sit 0.4 kg off on water alone, and 4 of"
                                + " these 6 days have been counted already.");

        // Looking back only a week reads the same weigh-ins, so it says the same.
        Explanation aWeek = RestingBurnPeople.named("an old weigh-in, then this week's, looking back a week")
                .explanation();
        assertThat(aWeek.value()).isEqualTo(e.value());
        assertThat(aWeek.bmr().why()).isEqualTo(b.why());
        assertThat(aWeek.bmr().weighInsApart()).isEmpty();
    }

    @Test
    void aStepInTheWeighInsIsReadOnEachSideNotAcross() {
        for (String id : List.of("a new scale", "an old weigh-in inside the days looked back over")) {
            BmrWorking b = working(id);
            assertThat(b.segments()).as(id).hasSize(2);
            assertThat(b.held()).as(id).isFalse();
            assertThat(b.why().get(0)).as(id).contains(" days that count between your weigh-ins on 3 and 30 June ");
            assertThat(b.why().get(1))
                    .as(id)
                    .startsWith("That agrees with your resting burn, within its give or take: ");
            assertThat(b.next())
                    .as(id)
                    .isEqualTo(
                            "If one of those weigh-ins is a wrong entry, correct or delete it. Otherwise there's nothing"
                                    + " to do.");
            // The step isn't a lag in the trend, so the trend isn't blamed for it.
            assertThat(b.trendOff()).as(id).isFalse();
        }
        BmrWorking scale = working("a new scale");
        assertThat(scale.notes())
                .containsExactly("Between 25 and 26 June your weigh-ins step up 3.3 kg, more than body fat changes in a"
                        + " day. That's more likely another scale, a wrong entry or water, so the change is read on"
                        + " each side of the step, not across it.");
        // The day across the step was logged, and can't count: the title says "count", not "logged".
        assertThat(scale.daysTitle()).isEqualTo("26 of the 27 days count");
        assertThat(scale.dayNotes())
                .containsExactly("The day across the step is left out: there's no weight change to read over it.");
        // Days by their own dates: 22 before the step and 4 after it, the 26 that count.
        assertThat(scale.equation().heading()).isEqualTo("An average day, 3 to 24 June and 26 to 29 June");
        assertThat(Math.abs(row(scale, BmrScaleRole.FIGURE).value()
                        - row(scale, BmrScaleRole.BEFORE).value()))
                .isLessThan(10);
    }

    @Test
    void daysFilledInLaterAreNeverWhatItIsWorkedOutFrom() {
        Explanation e = RestingBurnPeople.named("days filled in later").explanation();
        BmrWorking b = e.bmr();

        assertThat(b.daysLogged()).isZero();
        assertThat(b.days())
                .hasSize(12)
                .allSatisfy(day -> assertThat(day.kind()).isEqualTo(BmrDayKind.FILLED_LATER));
        assertThat(b.confidence()).isEqualTo(BmrConfidence.STARTING);
        assertThat(e.value()).isEqualTo(b.prior());
        assertThat(b.why())
                .containsExactly(
                        "The 12 days between your weigh-ins on 18 and 30 June were filled in later, which is an estimate,"
                                + " so there's nothing of your own to work it out from.",
                        "For now it's the usual figure for your height, weight, age and sex.");
        // The weight change is still there to see: it's the eating that isn't.
        assertThat(b.equation().weightChange()).isNotNull();
        assertThat(b.equation().eaten()).isNull();
        assertThat(b.equation().resting()).isNull();
        assertThat(b.equation().caption()).endsWith("Still needed: what you ate, logged and not filled in later.");
        assertThat(b.daysTitle()).isEqualTo("0 of the 12 days are logged");
        assertThat(b.dayNotes())
                .containsExactly("Days filled in later aren't counted: they're estimates, and some are worked out from"
                        + " your resting burn itself.");
        assertThat(b.next())
                .isEqualTo("Log what you eat as you go, from here on: days filled in later are estimates, so they can't"
                        + " count.");
    }

    @Test
    void aLongRunOfDaysNotLoggedIsLeftOutNotFilledIn() {
        Explanation e = RestingBurnPeople.named("few days logged").explanation();
        BmrWorking b = e.bmr();

        assertThat(b.segments()).hasSize(2);
        assertThat(b.periodDays()).isEqualTo(9);
        assertThat(b.why().get(0))
                .isEqualTo("The 9 days you logged between your weigh-ins on 3 and 30 June put it at 2,272 on their own,"
                        + " give or take 730.");
        assertThat(b.notes())
                .containsExactly(
                        "Your 17 weigh-ins from 10 to 26 June aren't used: the days around them aren't logged.");
        assertThat(b.weighInsApart()).hasSize(17);
        // Every date on the sheet counts the days one way: 6 and 3 that count, 18 between them, 27 in all.
        assertThat(b.equation().heading()).isEqualTo("An average day, 3 to 8 June and 27 to 29 June");
        assertThat(b.daysTitle()).isEqualTo("9 of the 27 days count");
        assertThat(b.days().stream().filter(day -> day.kind() == BmrDayKind.LEFT_OUT))
                .hasSize(18);
        assertThat(b.dayNotes())
                .containsExactly(
                        "The 18 days between your weigh-ins on 9 and 27 June aren't logged. That's too many to take"
                                + " as being like the days around them, so they're left out.");
        // The kilos are the two stretches' added up, which no two weigh-ins on the picture show.
        assertThat(b.equation().weightLine())
                .isEqualTo("A kilo of body weight is about 7,700 kcal, so 0.26 kg lost over 9 days, the two stretches"
                        + " together, is −222 kcal a day.");
        // The one thing to do follows from the note above it: it never says "nothing you need to do".
        assertThat(b.next())
                .isEqualTo("Log what you eat on more of your days: a weigh-in only counts when the days around it are"
                        + " logged, and 17 of your last 28 weigh-ins couldn't be used.");
    }

    // ---- Weigh-ins that are out ----

    @Test
    void aWeighInTypedWrongIsLeftOutAndNamed() {
        Explanation e = RestingBurnPeople.named("a weigh-in typed wrong").explanation();
        BmrWorking b = e.bmr();
        Explanation without =
                RestingBurnPeople.steadyTo(5).weighIns(3, 0, 89.7, 89.6).explain();

        assertThat(b.weighInsLeftOut()).extracting(BmrWeighIn::kg).containsExactly(8.95);
        assertThat(b.weighIns()).extracting(BmrWeighIn::kg).doesNotContain(8.95);
        // The figure is what it would be had it never been typed.
        assertThat(e.value()).isCloseTo(without.value(), Offset.offset(1.0));
        assertThat(b.notes())
                .containsExactly(
                        "The weigh-in of 8.95 kg on 26 June is left out: it's too far from your others to be a weight.");
        assertThat(b.next()).isEqualTo("Correct or delete the weigh-in of 8.95 kg on 26 June.");
    }

    @Test
    void aStrayWeighInIsLeftOutAndNamed() {
        BmrWorking b = working("two digits swapped");

        assertThat(b.weighInsLeftOut()).extracting(BmrWeighIn::kg).containsExactly(98.7);
        assertThat(b.notes())
                .containsExactly(
                        "The weigh-in of 98.7 kg on 20 June is left out: it's 8.9 kg above the weigh-ins either side of"
                                + " it.");
        assertThat(b.next())
                .isEqualTo("Check the weigh-in of 98.7 kg on 20 June, and correct or delete it if it's wrong.");
        assertThat(b.why().get(1)).startsWith("That agrees with your resting burn, within its give or take: ");
    }

    @Test
    void theLatestWeighInOutOfLineWaitsForTheNextOne() {
        Explanation e = RestingBurnPeople.named("today's weigh-in is 6 kg up").explanation();
        BmrWorking b = e.bmr();

        // It can't be called wrong until a weigh-in after it says so, so it's set aside and nothing moves.
        assertThat(b.weighInsLeftOut()).isEmpty();
        assertThat(b.weighInsApart()).containsExactly(new BmrWeighIn(RestingBurnCases.TODAY, 95.6));
        assertThat(b.periodTo()).isEqualTo(RestingBurnCases.TODAY.minusDays(3));
        assertThat(b.why())
                .containsExactly(
                        "The 24 days between your weigh-ins on 3 and 27 June put it at 2,191 on their own, give or take"
                                + " 200.",
                        "Those days have all been counted already, so your resting burn stays at 2,105.");
        // It didn't move, so the picture has no row for yesterday to say the same again.
        assertThat(b.scale())
                .extracting(BmrScaleRow::label)
                .containsExactly("These 24 days on their own", "Your resting burn");
        assertThat(b.movedNote()).isEqualTo("It didn't move today: these days have all been counted already.");
        assertThat(b.notes())
                .containsExactly("Your weigh-in of 95.6 kg on 30 June is 6.1 kg above the one before it, more than body"
                        + " fat changes in 3 days. It's set aside until your next weigh-in shows whether it's a new"
                        + " level or a one-off.");
        assertThat(b.next())
                .isEqualTo("Weigh in again tomorrow: one more weigh-in shows whether 95.6 kg is a new level, such as a"
                        + " different scale, or a one-off to correct or delete.");
        assertThat(b.trendOff()).isFalse();
    }

    @Test
    void aDietsFirstWeeksCountForLessAndTheSheetSaysWhy() {
        Explanation e = RestingBurnPeople.named("two weeks into a diet").explanation();
        BmrWorking b = e.bmr();

        // Nearly 3 kg down in a fortnight is more than fat alone goes, so part is water, and the days
        // read it as 2,929 kcal a day of resting burn. The give or take says how little that can be
        // leaned on, the note says why, and the line itself stays plain.
        assertThat(b.why())
                .containsExactly(
                        "The 14 days between your weigh-ins on 16 and 30 June put it at 2,929 on their own, give or take"
                                + " 650.",
                        "With your weight changing this fast, that's too rough to move it far: today it went from 2,035"
                                + " to 2,046.");
        // One note: the trend lagging a fast change isn't news, and said beside this it would pull the
        // other way. The change is the one the equation shows, to the hundredth, so the sheet has one
        // size for it. The fastest fat goes is a rate, which can't be read as how much of it was fat.
        // And it says which number the water affects: what these days put it at, not the figure.
        assertThat(b.notes())
                .containsExactly("Your weight fell 2.87 kg in 14 days, along the line through your weigh-ins. Body fat"
                        + " rarely changes faster than about 0.9 kg a week, so some of that is likely water, which"
                        + " makes these days put it too high.");
        assertThat(b.equation().weightLine()).contains("2.87 kg lost over 14 days");
        assertThat(b.trendOff()).isFalse();
        // Nothing to slow down or put right, and the sheet says so: it's what the figure does, not advice.
        assertThat(b.next())
                .isEqualTo("Nothing to change: keep weighing in and logging. A change this fast is partly water, which"
                        + " your resting burn already allows for. Once it slows, your days count in full.");
        // A line that climbs for a fortnight is the estimate leaving the usual figure, and it's said to be.
        assertThat(b.historyNote())
                .isEqualTo("It began at the usual figure for your height, weight, age and sex and moves towards what"
                        + " your own days say. The line is the estimate settling, not your body changing.");
        assertThat(e.worked())
                .contains("give or take from a fast change = 7,700 × (2.87 − 1.89) kg ÷ 14 days = 541")
                .contains("give or take, these 14 days = √(368² + 541²) = 654, shown as 650");
    }

    @Test
    void daysWhoseOwnAnswerIsBelowZeroAreToldItCannotBe() {
        Explanation e =
                RestingBurnPeople.named("a first week with the scale climbing").explanation();
        BmrWorking b = e.bmr();

        // The scale climbed 1.65 kg in six days, more than everything eaten could account for, so the
        // days' own answer comes out below zero. The weigh-ins are still what's read, and the number
        // is still shown, as the term that makes the equation add up. But it's never left to stand
        // as if it were a reading: wherever it's given, the same sentence says it can't be right, and
        // it has no give or take, as a number that can't be right has none worth saying.
        assertThat(b.equation().resting()).isNegative();
        assertThat(b.why())
                .containsExactly(
                        "The 6 days between your weigh-ins on 24 and 30 June put it at −318 on their own, which can't be"
                                + " right: a resting burn is never below zero.",
                        "So those days count for less: today it went from 1,791 to 1,782.");
        assertThat(b.equation().caption())
                .contains("On these 6 days alone that's −318, which can't be right: a resting burn is never below"
                        + " zero. The app goes by your resting burn, 1,782,");
        assertThat(row(b, BmrScaleRole.DAYS).plusMinus()).isNull();
        assertThat(e.worked())
                .contains("= −318, which can't be right: a resting burn is never below zero")
                // A give or take the sheet doesn't show isn't said to be shown as anything.
                .contains("give or take, these 6 days = √(829² + 1,113²) = 1,388\n")
                // And the working gives one answer for how far it moves: the first is how far it would.
                .contains("how far it would move = ")
                .contains("so how far it moves is cut by (1,746 ÷ 2,109)² to 0.4%");
        // The small step has the one reason the why gave it, and why days this far out count at all.
        assertThat(b.movedNote())
                .isEqualTo("Today it moved 0.4% of the way from yesterday's figure to what these days say. The step is"
                        + " small because what they say can't be right. One odd stretch of days can't drag your resting"
                        + " burn away, but something that lasts still moves it, slowly.");
        // The figure itself stays a believable one, near the usual figure for someone like them.
        assertThat(e.value()).isBetween(1700.0, 1900.0);
        assertThat(b.confidenceLabel()).isEqualTo("Rough estimate");
        // Why it happens, and that there's nothing to put right if the weigh-ins are.
        assertThat(b.notes())
                .containsExactly("Your weight rose 1.65 kg in 6 days, along the line through your weigh-ins. Body fat"
                        + " rarely changes faster than about 0.9 kg a week, so some of that is likely water, which"
                        + " makes these days put it too low.");
        assertThat(b.equation().weightLine()).contains("1.65 kg gained over 6 days");
        // Water is named in the step itself, since the note that explains it comes after it.
        assertThat(b.next())
                .isEqualTo("Check that your weigh-ins from 24 to 30 June are right and from one scale. If they are,"
                        + " carry on as you are: a rise this fast is partly water, which passes.");
        // Everyone whose days come out above zero is told nothing of the kind.
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            BmrWorking other = person.explanation().bmr();
            Double resting = other.equation() == null ? null : other.equation().resting();
            boolean below = resting != null && other.equation().known() && resting < 0;
            assertThat(String.join(" ", other.why()).contains("can't be right"))
                    .as(person.id())
                    .isEqualTo(below && !"windowed".equals(other.method()) && other.flag() == null);
        }
    }

    @Test
    void daysBelowZeroNeverStandAsAFirstFigure() {
        // With no profile there's no usual figure, so the first answer pinned tightly enough stands as
        // the figure. Someone who logs a part of what they eat and whose watch counts a lot can have
        // days pinned tightly below zero, and that never stands (§5.3): there's no figure, the sheet
        // says why, and the thing to do is what would give one.
        Explanation e =
                RestingBurnPeople.named("no profile, logs only breakfast").explanation();
        BmrWorking b = e.bmr();

        assertThat(e.value()).isNull();
        assertThat(b.equation().resting()).isNegative();
        assertThat(RestingBurnSheet.header(e, b)).isEqualTo("Resting burn: no figure yet");
        assertThat(b.why())
                .containsExactly(
                        "The 27 days between your weigh-ins on 3 and 30 June put it at −689 on their own, which can't"
                                + " be right: a resting burn is never below zero.",
                        "So there's no figure yet, and your profile has nothing to estimate one from.");
        assertThat(b.next())
                .isEqualTo("Add your height, date of birth and sex to your profile for a first estimate now. For one"
                        + " from your own days, log the whole day, snacks and drinks too.");
        // The number is in the equation, as the term that makes it add up, and called impossible there too.
        assertThat(b.equation().caption())
                .isEqualTo("Resting isn't measured: it's the number that makes the rest add up. On these 27 days alone"
                        + " that's −689, which can't be right: a resting burn is never below zero.");
        // One impossible number on a scale of its own would say nothing about how sure anything is.
        assertThat(b.scale()).isEmpty();
        assertThat(b.movedNote()).isNull();
        assertThat(e.worked())
                .contains("resting burn: none yet (what these 27 days say can't be right, and there's no usual figure"
                        + " to go by instead)");
        // Not one day of it was ever a figure.
        assertThat(b.history()).isEmpty();
    }

    @Test
    void lightDaysLoggedAndTheRestSkippedArePutDownToTheLogging() {
        Explanation e = RestingBurnPeople.named("logs only the lighter days").explanation();
        BmrWorking b = e.bmr();

        // The weight held, so it isn't water: what's logged is too little for it.
        assertThat(b.daysLogged()).isEqualTo(13);
        assertThat(b.equation().resting()).isLessThan(e.value() - 400);
        assertThat(b.why().get(1))
                .isEqualTo(
                        "That's well below your resting burn, and 12 of those 25 days aren't logged: today it stays at"
                                + " 2,016.");
        assertThat(b.next())
                .isEqualTo(
                        "Log some of the days you'd usually skip too. The days you logged are light for what your weight"
                                + " did, and if only lighter days are logged, your resting burn drifts low.");
        assertThat(b.dayNotes())
                .containsExactly(
                        "The 12 days not logged are taken to be like the ones that are, which widens the give or take.");
    }

    // ---- How much there is to go on ----

    @Test
    void someoneNewHasAStartingFigureAndIsToldWhatMakesItTheirOwn() {
        Explanation e = RestingBurnPeople.named("first weigh-in").explanation();
        BmrWorking b = e.bmr();

        assertThat(b.confidence()).isEqualTo(BmrConfidence.STARTING);
        // "Starting figure" would name two numbers once it moves, so the label says what it is: rough.
        assertThat(b.confidenceLabel()).isEqualTo("Rough estimate");
        assertThat(e.value()).isEqualTo(b.prior());
        assertThat(b.why())
                .containsExactly(
                        "One weigh-in so far, and it takes two to see your weight change.",
                        "For now it's the usual figure for your height, weight, age and sex.");
        assertThat(b.next())
                .isEqualTo("Weigh in again over the next few days and log what you eat. After about a week of both, it"
                        + " starts to become your own.");
        // Nothing to put in the equation yet, so it's given in words with no blanks.
        assertThat(b.equation().known()).isFalse();
        // Said as what's to come, so it can't be read against the line above it.
        assertThat(b.equation().heading()).isEqualTo("How it will be worked out");
        assertThat(b.equation().caption())
                .startsWith("Resting burn isn't measured. Once you've weighed in a few times");
        assertThat(b.scale()).singleElement().satisfies(only -> {
            assertThat(only.role()).isEqualTo(BmrScaleRole.FIGURE);
            assertThat(only.label()).isEqualTo("Your resting burn");
        });
        // "Give or take" means one thing on every sheet: a range, and the chances of being in it.
        assertThat(b.giveOrTakeNote())
                .isEqualTo("Give or take 260: your true resting burn is probably between 1,494 and 2,014, about two"
                        + " chances in three. That's how far the usual figure for someone's height, weight, age and sex"
                        + " tends to be from their true resting burn.");
    }

    @Test
    void itIsAStartingFigureUntilTheDataHasMadeItTheirOwn() {
        // Three days in the days have hardly moved it, and it isn't called an early read.
        BmrWorking three = working("three days in");
        assertThat(three.confidenceLabel()).isEqualTo("Rough estimate");
        assertThat(three.why().get(1))
                .startsWith("Over only 3 days that's too rough to move it far from the usual figure for your height,"
                        + " weight, age and sex: ");
        // How far along they are comes with how long it takes, so "about a week" isn't a week from now,
        // and the next label up is named with the one they have, so neither is met for the first time.
        assertThat(three.next())
                .isEqualTo("Keep weighing in and logging what you eat. You have 3 days so far: at about a week it goes"
                        + " from a rough estimate to an early read, and at about four weeks it's firm.");

        BmrWorking ten = working("ten days in");
        assertThat(ten.confidenceLabel()).isEqualTo("Early read");
        assertThat(ten.why().get(0))
                .isEqualTo("The 10 days between your weigh-ins on 20 and 30 June put it at 2,285 on their own, give or"
                        + " take 450.");
        // The verdict a reader is owed when the two numbers are far apart: why it hasn't gone all the way.
        assertThat(ten.why().get(1))
                .isEqualTo("That's still rough, so your resting burn moves up towards it a step a day, not all at once:"
                        + " today it went from 1,799 to 1,814.");
        // Their days put it outside the range the figure gives itself, so the range says where it's heading.
        assertThat(ten.giveOrTakeNote())
                .endsWith(" On their own, these 10 days put it above that range, and it's moving up towards them.");
        assertThat(ten.next())
                .isEqualTo("Keep weighing in and logging what you eat. You have 10 days so far, and at about four weeks"
                        + " it's firm.");

        // With a week nearly up it's "a few more", not "at about a week" beside "6 days so far".
        assertThat(working("an old weigh-in, then this week's").next())
                .isEqualTo("Keep weighing in and logging what you eat. You have 6 days so far: a few more should take"
                        + " it from a rough estimate to an early read, and about four weeks makes it firm.");
        // Looking back only a week, weigh-ins never get far enough apart for firm, so it isn't promised.
        assertThat(working("an old weigh-in, then this week's, looking back a week")
                        .next())
                .isEqualTo("Keep weighing in and logging what you eat. You have 6 days so far: a few more should take"
                        + " it from a rough estimate to an early read.");
    }

    @Test
    void backAfterALongGapTheFigureSaysWhenItWasLastChecked() {
        Explanation e =
                RestingBurnPeople.named("back after two months, first weigh-in").explanation();
        BmrWorking first = e.bmr();
        // One weigh-in in the days looked back over reaches to the one before the gap, and one logged
        // day in seventy doesn't stand for the rest: there's no answer from them, and none is given.
        assertThat(first.weighIns()).hasSize(2);
        assertThat(first.periodDays()).isEqualTo(70);
        assertThat(first.equation().resting()).isNull();
        assertThat(first.equation().eaten()).isNull();
        assertThat(first.equation().weightChange()).isNotNull();
        assertThat(first.confidenceLabel()).isEqualTo("Last checked 21 April");
        assertThat(first.why())
                .containsExactly(
                        "Your weight is up 1.8 kg since your weigh-in on 21 April, but only 1 of those 70 days is"
                                + " logged, too few to say what you ate over them.",
                        "So it stays at 2,124, where your weigh-ins and logged days up to 21 April left it.");
        assertThat(first.next())
                .isEqualTo("Keep weighing in, and log what you eat from here on: about a week of both brings it up to"
                        + " date. There's no need to fill in the days you missed.");
        assertThat(first.scale()).singleElement();

        BmrWorking aWeekIn = working("back after two months, a week in");
        assertThat(aWeekIn.confidenceLabel()).isEqualTo("Firm");
        // It says where a firm figure is coming from, when this week can't be it.
        assertThat(aWeekIn.why().get(1))
                .startsWith("Over only 6 days that's too rough to move it far from where your weigh-ins and logged days"
                        + " up to 21 April put it: ");

        BmrWorking noWeighIns = working("no weigh-ins lately");
        assertThat(noWeighIns.confidenceLabel()).isEqualTo("Last checked 31 May");
        assertThat(noWeighIns.why().get(0))
                .isEqualTo("You haven't weighed in since 31 May, so there's no weight change to work it out from.");
        assertThat(noWeighIns.next())
                .isEqualTo("Weigh in: one weigh-in brings it up to date with the days you've logged since.");
        // What they've logged is shown, and the weight change is what's named as missing.
        assertThat(noWeighIns.equation().eaten()).isNotNull();
        assertThat(noWeighIns.equation().caption()).endsWith("Still needed: your weight change.");
    }

    @Test
    void nobodyIsAskedToLogWhenTheFigureIsFine() {
        for (String id : List.of("steady", "one day in three logged", "weekly weigh-ins")) {
            BmrWorking b = working(id);
            assertThat(b.confidence()).as(id).isEqualTo(BmrConfidence.FIRM);
            assertThat(b.next())
                    .as(id)
                    .isEqualTo("Nothing you need to do: it keeps itself up to date as you weigh in and log.");
        }
        // Someone who only weighs in keeps a fair starting figure, isn't told to log, and isn't shown
        // a row of empty days.
        BmrWorking weighsIn = working("weighs in, never logs food");
        assertThat(weighsIn.next()).startsWith("Nothing you need to do: this is a fair estimate to go on.");
        assertThat(weighsIn.daysTitle()).isNull();
    }

    @Test
    void aShortLookBackIsNamedWhenItIsWhatHoldsTheFigureBack() {
        BmrWorking b = working("a month in, looking back a week");

        assertThat(b.next())
                .isEqualTo(
                        "Set resting burn to look back 28 days, the usual, in Calculations: over 7 days your weigh-ins"
                                + " can't pin a weight change, so it learns slowly.");
        // Not for someone whose week is all there is.
        assertThat(working("an old weigh-in, then this week's, looking back a week")
                        .next())
                .startsWith("Keep weighing in and logging what you eat.");
    }

    @Test
    void aPastDayIsToldAsThatDay() {
        BmrWorking b = working("steady, a past day");

        assertThat(b.periodTo()).isEqualTo(RestingBurnCases.TODAY.minusDays(5));
        assertThat(b.why().get(1))
                .startsWith("That agrees with your resting burn, within its give or take: that day it went from ");
        assertThat(b.scale())
                .extracting(BmrScaleRow::label)
                .containsExactly("The day before", "These 27 days on their own", "That day");
        assertThat(b.movedNote()).startsWith("That day it moved 2.3% of the way from the figure the day before to ");
    }

    // ---- Flags, and no figure ----

    @Test
    void aFigureThatLooksWrongSaysSoAndWhatToDo() {
        Explanation e = RestingBurnPeople.named("logs only part of each day").explanation();
        BmrWorking b = e.bmr();

        assertThat(b.flag()).isEqualTo("Looks too low");
        assertThat(e.value()).isLessThan(b.bandLow());
        assertThat(RestingBurnSheet.header(e, b)).isEqualTo("Resting burn: 719 kcal a day · Looks too low");
        assertThat(b.why())
                .containsExactly(
                        "719 looks too low: from your height, weight, age and sex, about 1,370 to 2,470 is expected.",
                        "It's the number that makes your logged food match your weight, so food left out of the log"
                                + " shows up here.");
        // Where the number is heading, and that the day's balance is still about right with it: said, and
        // never as the last word.
        assertThat(b.notes())
                .containsExactly(
                        "The 27 days between your weigh-ins on 3 and 30 June put it at 611 on their own, so your resting"
                                + " burn keeps moving down, a step a day, until the whole day is logged.",
                        "Your daily balance still comes out about right: the food missing from your log is missing from"
                                + " this number too. But it isn't your real resting burn.");
        // No give or take anywhere, in the working either, and no chart of a number that isn't theirs.
        assertThat(e.worked()).doesNotContain("flagged").doesNotContain("give or take = ");
        assertThat(b.historyTitle()).isNull();
        assertThat(b.next())
                .isEqualTo(
                        "Log the whole day from here on, snacks and drinks too. If you already do, check for activity"
                                + " counted twice.");

        BmrWorking above = working("far more eaten than the range allows");
        assertThat(above.flag()).isEqualTo("Looks too high");
        assertThat(above.why().get(1))
                .isEqualTo(
                        "It's the number that makes your logs match your weight, so activity that wasn't recorded, or"
                                + " food logged twice, shows up here.");
        assertThat(above.next())
                .isEqualTo("Log any exercise that isn't being recorded, and check for food logged twice.");
    }

    @Test
    void withNoFigureTheQuickestWayToOneIsNamed() {
        Explanation tooRough =
                RestingBurnPeople.named("no profile, three days in").explanation();
        assertThat(tooRough.value()).isNull();
        assertThat(tooRough.bmr().why().get(1))
                .isEqualTo(
                        "Over only 3 days that's too rough to stand as your resting burn, and your profile has nothing"
                                + " to estimate one from.");
        assertThat(tooRough.bmr().next())
                .isEqualTo("Add your height, date of birth and sex to your profile for a first estimate now, or keep"
                        + " weighing in and logging: about a week and a half of both gives a first figure.");
        // What the days say is still drawn, as the days' own, with how rough it is.
        assertThat(tooRough.bmr().scale())
                .singleElement()
                .satisfies(only -> assertThat(only.role()).isEqualTo(BmrScaleRole.DAYS));
        assertThat(tooRough.bmr().equation().caption()).endsWith("That's too rough yet to be your resting burn.");

        Explanation noWeight =
                RestingBurnPeople.named("logs food, never weighs in").explanation();
        assertThat(noWeight.value()).isNull();
        assertThat(noWeight.bmr().next())
                .isEqualTo(
                        "Weigh in. One weigh-in gives a first estimate, and about a week of weigh-ins and logged food"
                                + " starts to make it your own.");
        // What they logged isn't shown as a blank.
        assertThat(noWeight.bmr().equation().eaten()).isEqualTo(2300);
        assertThat(noWeight.bmr().notes()).isEmpty();

        // Someone with nothing at all gets the same sheet: what it is, and the first step.
        Explanation nothing = RestingBurnPeople.named("nothing yet").explanation();
        assertThat(nothing.value()).isNull();
        assertThat(nothing.bmr().why())
                .containsExactly(
                        "You haven't weighed in yet, and resting burn is worked out from how your weight changes.",
                        "Even a first estimate needs your weight, so there's no figure yet.");
        assertThat(nothing.bmr().next()).isEqualTo(noWeight.bmr().next());
        assertThat(nothing.bmr().equation().known()).isFalse();
        assertThat(nothing.formula()).isEmpty();

        // Ten days of weigh-ins and logging pin a first figure with no profile at all.
        Explanation pinned = RestingBurnPeople.named("no profile, ten days in").explanation();
        assertThat(pinned.value()).isNotNull();
        assertThat(pinned.bmr().prior()).isNull();
        assertThat(pinned.bmr().confidenceLabel()).isEqualTo("Early read");
        assertThat(pinned.bmr().notes())
                .containsExactly("There's no usual figure to steady it: add your height, date of birth and sex to your"
                        + " profile, or set a starting figure in Calculations.");
    }

    @Test
    void theEarlierMethodStillExplainsItself() {
        BmrWorking b = working("the earlier method");

        assertThat(b.method()).isEqualTo("windowed");
        assertThat(b.fromWeighIns()).isFalse();
        // It works out no give or take, so it claims none.
        assertThat(b.confidenceLabel()).isNull();
        assertThat(b.plusMinus()).isNull();
        assertThat(b.why()).hasSize(2);
        assertThat(b.why().get(0)).contains("weight trend");
        assertThat(b.next()).isNotBlank();
        assertThat(b.weighInsNote())
                .isEqualTo("This method reads the weight change from your weight trend, not from the weigh-ins"
                        + " themselves.");
    }

    /**
     * A range that leaves out what the days themselves say reads as a contradiction unless it's said
     * where the figure is heading. It's said only then, and the same way round as the why says it.
     */
    @Test
    void theRangeSaysWhereTheFigureIsHeadingWhenTheDaysPutItOutside() {
        SoftAssertions soft = new SoftAssertions();
        int said = 0;
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            Explanation e = person.explanation();
            BmrWorking b = e.bmr();
            String id = person.id();
            if (!b.fromWeighIns() || b.giveOrTakeNote() == null) {
                continue;
            }
            String verdict = b.why().get(1);
            Double days = b.equation().resting();
            boolean outside = days != null && Math.abs(days - Math.round(e.value())) > b.plusMinus();
            boolean following = verdict.contains(" towards it a step a day");
            boolean heading = b.giveOrTakeNote().contains(" put it ");
            soft.assertThat(heading).as(id).isEqualTo(following && outside);
            if (heading) {
                said++;
                boolean up = verdict.contains("moves up towards it");
                soft.assertThat(b.giveOrTakeNote())
                        .as(id)
                        .endsWith(
                                up
                                        ? " put it above that range, and it's moving up towards them."
                                        : " put it below that range, and it's moving down towards them.");
                soft.assertThat(days > e.value()).as(id).isEqualTo(up);
            }
            if (following) {
                // The verdict always gives the direction, and it's the one the two numbers show.
                soft.assertThat(verdict)
                        .as(id)
                        .contains(days > e.value() ? "moves up towards it" : "moves down towards it");
            }
        }
        soft.assertThat(said).as("people told where it's heading").isPositive();
        soft.assertAll();
    }

    /**
     * The picture of the last weeks draws the figure leaving the starting figure as a person's own
     * days come in. Read cold, a line that climbs for a fortnight is a body that changed in a
     * fortnight, so the picture says what the line is. Only where that's what it shows.
     */
    @Test
    void theLastWeeksSayTheLineIsTheEstimateSettling() {
        SoftAssertions soft = new SoftAssertions();
        for (RestingBurnPeople person : RestingBurnPeople.all()) {
            BmrWorking b = person.explanation().bmr();
            if (b.historyNote() == null) {
                continue;
            }
            String id = person.id();
            soft.assertThat(b.historyTitle()).as(id).isNotNull();
            soft.assertThat(b.flag()).as(id).isNull();
            soft.assertThat(b.prior()).as(id).isNotNull();
            soft.assertThat(b.fromWeighIns()).as(id).isTrue();
            String began = "It began at "
                    + (b.priorFromProfile()
                            ? "the usual figure for your height, weight, age and sex"
                            : "the starting figure you set");
            String settling = " The line is the estimate settling, not your body changing.";
            soft.assertThat(b.historyNote())
                    .as(id)
                    .isIn(
                            began + " and moves towards what your own days say." + settling,
                            began + " and has moved with your own days since." + settling);
        }
        soft.assertAll();
        assertThat(working("ten days in").historyNote())
                .isEqualTo("It began at the usual figure for your height, weight, age and sex and moves towards what"
                        + " your own days say. The line is the estimate settling, not your body changing.");
        // Days the lines above have just doubted aren't then said to be where the figure is heading.
        assertThat(working("a first week with the scale climbing").historyNote())
                .isEqualTo("It began at the usual figure for your height, weight, age and sex and has moved with your"
                        + " own days since. The line is the estimate settling, not your body changing.");
        // A month in, the picture shows it leaving the usual figure. Two months in, it shows a settled line.
        assertThat(working("a month in").historyNote()).isNotNull();
        assertThat(working("ten days in").historyNote()).isNotNull();
        assertThat(working("steady").historyNote()).isNull();
        // Nothing of their own has moved it, so there's nothing to explain.
        assertThat(working("first weigh-in").historyNote()).isNull();
        // Nor where their own days have hardly moved it: a level line needs no explaining.
        assertThat(working("an old weigh-in, then this week's").historyNote()).isNull();
        // No starting figure to have begun at.
        assertThat(working("no profile, ten days in").historyNote()).isNull();
        // A flagged figure has no picture of its last weeks at all.
        assertThat(working("logs only part of each day").historyNote()).isNull();
        // The coach is handed the same line under the same picture.
        assertThat(RestingBurnForCoach.sheet(
                                RestingBurnPeople.named("a month in").explanation())
                        .get("last4Weeks"))
                .asInstanceOf(InstanceOfAssertFactories.map(String.class, Object.class))
                .containsEntry("note", working("a month in").historyNote());
    }

    /** A sheet that says the weight trend isn't used doesn't list how the trend is worked out among its settings. */
    @Test
    void theSettingsListedAreTheOnesTheFigureRead() {
        assertThat(RestingBurnPeople.named("steady").explanation().settings())
                .extracting(SettingUsed::key)
                .contains("bmr.windowDays", "bmr.kcalPerKg")
                .doesNotContain("trend.method");
        // The earlier method reads its weight change from the trend, so there it's listed.
        assertThat(RestingBurnPeople.named("the earlier method").explanation().settings())
                .extracting(SettingUsed::key)
                .contains("trend.method");
    }

    private static BmrWorking working(String id) {
        return RestingBurnPeople.named(id).explanation().bmr();
    }
}
