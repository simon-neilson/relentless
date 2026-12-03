package app.relentless.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import com.anthropic.core.ObjectMappers;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Bulk back-load (FR-BACK-06): the old Diet sheet as CSV and XLSX, mappings proposed by Claude,
 * daily totals and itemising, text diaries, re-runs that add nothing, isolation and limits. Claude
 * is replaced by recorded responses. All data is synthetic.
 */
@Import(AiTestConfig.class)
class ImportsIntegrationTest extends IntegrationTest {

    /** The old Diet sheet's layout, exported as CSV. */
    private static final String DIET_CSV = """
            Date,Calories,Protein (g),Carbs,Fat,Notes,Workout,Alcohol,Weight (kg),Waist
            3/03/2025,2150,160,210,70,Porridge and berries; chicken salad; salmon with rice,Y,,92.4,98
            4/03/2025,2400,150,250,85,"Eggs on toast; ham sandwich; pizza night",,2 beers,92.1,
            5/03/2025,1900,170,150,60,Protein shake; tuna wrap; steak and veg,Legs,,91.8,97.5
            """;

    /**
     * The newer Diet sheet: "kCal in" beside worked-out columns that aren't entries, such as "kCal
     * out", "Activity Out" and averages, and a weigh-in on a day with no food, where the sheet's
     * own sums show 0.
     */
    private static final String NEWER_DIET_CSV = """
            Date,weight,weight_avg,waist,kCal in,Activity Out (kcal),Smoothed BMR,kCal out,Deficit,Workout,Alcohol,Protein,Carbs,Sugar,Fibre,Fat,Thigh circumference,Visceral Fat cm2
            3/03/2025,92.4,92.5,98,2150,450,1990,2440,-290,x,,160,210,40,25,70,58,140
            4/03/2025,92.1,92.3,,2400,300,1990,2290,110,x,x,150,250,55,20,85,,
            5/03/2025,91.8,92.1,97.5,0,0,1990,100,-100,,,,,,,,,
            """;

    /** Something that isn't the Diet sheet, so Claude proposes the mapping. */
    private static final String OTHER_CSV = """
            Logged on,What I ate,Energy,Body mass (kg),Moved
            2025/03/10,Toast; soup; curry,2050,93.0,yes
            2025/03/11,Muesli; sushi; roast chicken,2210,92.7,
            """;

    private static final String DIARY = """
            Food diary (synthetic)
            2025-03-03
            Porridge and berries for breakfast. Chicken salad for lunch.
            A beer with dinner.
            4 Mar 2025: eggs on toast, then a 40 minute walk.
            """;

    @Autowired
    private RecordedClaude claude;

    @AfterEach
    void reset() {
        claude.reset();
    }

    @Test
    void theDietSheetComesInAsDailyTotalsThatCanBeSavedAndUndone() {
        TestUser user = Consents.consentedUser(api);

        JsonNode job = upload(user, "diet.csv", DIET_CSV, HttpStatus.OK);
        assertThat(job.get("kind").stringValue()).isEqualTo("CSV");
        assertThat(job.get("status").stringValue()).isEqualTo("MAPPED");
        assertThat(job.get("mappingSource").stringValue()).isEqualTo("DETECTED");
        assertThat(job.get("rows").intValue()).isEqualTo(3);
        assertThat(job.get("preview")).hasSize(3);
        JsonNode mapping = job.get("mapping");
        assertThat(mapping.get("dateColumn").stringValue()).isEqualTo("Date");
        assertThat(mapping.get("kcal").stringValue()).isEqualTo("Calories");
        assertThat(mapping.get("proteinG").stringValue()).isEqualTo("Protein (g)");
        assertThat(mapping.get("notes").stringValue()).isEqualTo("Notes");
        assertThat(mapping.get("alcoholAs").stringValue()).isEqualTo("MARK");
        assertThat(mapping.get("measurements").findValuesAsString("typeKey")).containsExactly("weight", "waist");
        assertThat(mapping.get("activities").get(0).get("type").stringValue()).isEqualTo("workout");
        assertThat(job.get("estimate").get("days").intValue()).isEqualTo(3);

        JsonNode mapped = setMapping(user, job, "DAILY_TOTALS");
        assertThat(mapped.get("mappingSource").stringValue())
                .as("confirmed as detected")
                .isEqualTo("DETECTED");
        JsonNode ready = run(user, id(job));
        assertThat(ready.get("status").stringValue()).isEqualTo("READY");
        assertThat(claude.requests()).as("daily totals cost no AI").isEmpty();

        JsonNode draft = draft(user, ready);
        assertThat(draft.get("origin").stringValue()).isEqualTo("IMPORT");
        assertThat(draft.get("importJobId").stringValue()).isEqualTo(id(job));
        assertThat(draft.get("days")).hasSize(3);
        JsonNode first = draft.get("days").get(0);
        assertThat(first.get("date").stringValue()).isEqualTo("2025-03-03");
        assertThat(first.get("kcal").decimalValue()).isEqualByComparingTo("2150");
        assertThat(kinds(first)).containsExactly("FOOD", "MEASUREMENT", "MEASUREMENT", "ACTIVITY");
        JsonNode total = first.get("items").get(0);
        assertThat(total.get("sourceRef").stringValue()).matches("import:[0-9a-f]{64}");

        // The file's rows carry the same references, so the draft can be shown beside them.
        JsonNode sheet = api.body(api.get("/api/v1/imports/" + id(job) + "/rows", user.accessToken()));
        assertThat(sheet.get("headers").get(0).stringValue()).isEqualTo("Date");
        assertThat(sheet.get("rows")).hasSize(3);
        assertThat(sheet.get("more").booleanValue()).isFalse();
        assertThat(sheet.get("rows").get(0).get("number").intValue()).isEqualTo(1);
        assertThat(sheet.get("rows").get(0).get("sourceRef").stringValue())
                .isEqualTo(total.get("sourceRef").stringValue());
        assertThat(api.get("/api/v1/imports/" + id(job) + "/rows?sheet=Nope", user.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
        JsonNode entry = total.get("entry");
        assertThat(entry.get("description").stringValue()).isEqualTo("Daily total (imported)");
        assertThat(entry.get("provenance").stringValue()).isEqualTo("PRECISE");
        assertThat(entry.get("food").get("proteinG").decimalValue()).isEqualByComparingTo("160");
        assertThat(entry.get("assumptions").get(0).stringValue())
                .isEqualTo("Porridge and berries; chicken salad; salmon with rice");
        assertThat(first.get("items").get(3).get("entry").get("description").stringValue())
                .isEqualTo("Workout (imported)");
        assertThat(first.get("items")
                        .get(3)
                        .get("entry")
                        .get("activity")
                        .get("activeKcal")
                        .isNull())
                .isTrue();
        JsonNode second = draft.get("days").get(1);
        assertThat(kinds(second)).containsExactly("FOOD", "MEASUREMENT");
        assertThat(second.get("items")
                        .get(0)
                        .get("entry")
                        .get("assumptions")
                        .get(0)
                        .stringValue())
                .isEqualTo("Alcohol: 2 beers");
        assertThat(draft.get("days")
                        .get(2)
                        .get("items")
                        .get(3)
                        .get("entry")
                        .get("description")
                        .stringValue())
                .isEqualTo("Workout (imported): Legs");

        // Saved as one changeset, with the entries marked as imported.
        JsonNode committed = api.body(api.post("/api/v1/drafts/" + id(draft) + "/commit", user.accessToken(), null));
        String changeset = committed.get("changesetId").stringValue();
        JsonNode day = api.body(api.get("/api/v1/days/2025-03-03", user.accessToken()));
        assertThat(day.get("entries")).hasSize(4);
        assertThat(day.get("entries").findValuesAsString("source")).containsOnly("IMPORT");
        assertThat(day.get("totals").get("kcal").decimalValue()).isEqualByComparingTo("2150");

        // Undo takes the whole import back out.
        assertThat(api.post("/api/v1/changesets/" + changeset + "/undo", user.accessToken(), null))
                .hasStatusOk();
        assertThat(api.body(api.get("/api/v1/days/2025-03-03", user.accessToken()))
                        .get("entries"))
                .isEmpty();
        assertThat(api.body(api.get("/api/v1/days/2025-03-05", user.accessToken()))
                        .get("entries"))
                .isEmpty();
    }

    @Test
    void anUploadARunAndASaveEachReportHowFarTheyHaveGot() {
        TestUser user = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        String uploading = UUID.randomUUID().toString();
        assertThat(api.get("/api/v1/progress/" + uploading, user.accessToken()))
                .as("nothing until the request starts")
                .hasStatus(HttpStatus.NOT_FOUND);

        MvcTestResult uploaded = mvc.post()
                .uri("/api/v1/imports?progress=" + uploading)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken())
                .multipart()
                .file(new MockMultipartFile("file", "diet.csv", "text/csv", DIET_CSV.getBytes(StandardCharsets.UTF_8)))
                .exchange();
        assertThat(uploaded).hasStatusOk();
        JsonNode job = api.body(uploaded);
        JsonNode upload = progress(user, uploading);
        assertThat(upload.get("stage").stringValue()).isEqualTo("SAVING_IMPORT");
        assertThat(upload.get("step").intValue()).isEqualTo(3);
        assertThat(upload.get("steps").intValue()).isEqualTo(3);
        assertThat(upload.get("finished").booleanValue()).isTrue();
        assertThat(api.get("/api/v1/progress/" + uploading, other.accessToken()))
                .as("only its owner can follow it")
                .hasStatus(HttpStatus.NOT_FOUND);

        setMapping(user, job, "DAILY_TOTALS");
        String running = UUID.randomUUID().toString();
        MvcTestResult ran =
                api.post("/api/v1/imports/" + id(job) + "/run?progress=" + running, user.accessToken(), null);
        assertThat(ran).hasStatusOk();
        JsonNode run = progress(user, running);
        assertThat(run.get("stage").stringValue()).isEqualTo("SAVING_DRAFT");
        assertThat(run.get("step").intValue()).isEqualTo(5);
        assertThat(run.get("steps").intValue()).isEqualTo(5);
        assertThat(run.get("done").intValue()).isEqualTo(1);
        assertThat(run.get("total").intValue()).as("one draft").isEqualTo(1);
        assertThat(run.get("finished").booleanValue()).isTrue();

        String saving = UUID.randomUUID().toString();
        JsonNode draft = draft(user, api.body(ran));
        assertThat(api.post("/api/v1/drafts/" + id(draft) + "/commit?progress=" + saving, user.accessToken(), null))
                .hasStatusOk();
        JsonNode save = progress(user, saving);
        assertThat(save.get("stage").stringValue()).isEqualTo("FINISHING");
        assertThat(save.get("step").intValue()).isEqualTo(2);
        assertThat(save.get("steps").intValue()).isEqualTo(2);
        assertThat(save.get("finished").booleanValue()).isTrue();
    }

    private JsonNode progress(TestUser user, String token) {
        MvcTestResult result = api.get("/api/v1/progress/" + token, user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    @Test
    void theNewerDietSheetIsDetectedAndAWorkoutMarkGivesWayToALoggedGymSession() {
        TestUser user = Consents.consentedUser(api);
        // A gym session already loaded from past training on the 4th.
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "ACTIVITY",
                                        "occurredOn",
                                        "2025-03-04",
                                        "description",
                                        "Upper body",
                                        "activity",
                                        Map.of("type", "strength", "activeKcal", 300))))))
                .hasStatus(HttpStatus.CREATED);
        ownerJdbc().update("update app.activity_entry set source = 'WORKOUT' where user_id = ?", user.id());
        // Weigh-ins already synced: one that differs from the sheet on the 3rd, the same one on the 4th.
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(
                                        Map.of(
                                                "kind",
                                                "MEASUREMENT",
                                                "occurredOn",
                                                "2025-03-03",
                                                "measurement",
                                                Map.of("typeKey", "weight", "value", 93.5)),
                                        Map.of(
                                                "kind",
                                                "MEASUREMENT",
                                                "occurredOn",
                                                "2025-03-04",
                                                "measurement",
                                                Map.of("typeKey", "weight", "value", 92.1))))))
                .hasStatus(HttpStatus.CREATED);

        JsonNode job = upload(user, "diet.csv", NEWER_DIET_CSV, HttpStatus.OK);

        assertThat(job.get("mappingSource").stringValue()).isEqualTo("DETECTED");
        JsonNode mapping = job.get("mapping");
        assertThat(mapping.get("kcal").stringValue()).isEqualTo("kCal in");
        assertThat(mapping.get("sugarG").stringValue()).isEqualTo("Sugar");
        assertThat(mapping.get("fibreG").stringValue()).isEqualTo("Fibre");
        // The nutritionist step gave sugar apart from the other carbs.
        assertThat(mapping.get("carbsExcludeSugar").booleanValue()).isTrue();
        assertThat(mapping.get("measurements").findValuesAsString("column"))
                .containsExactly("weight", "waist", "Thigh circumference");
        // The sheet works out visceral fat, so its thigh is the upper thigh that equation uses.
        assertThat(mapping.get("measurements").findValuesAsString("typeKey"))
                .containsExactly("weight", "waist", "upper_thigh");
        setMapping(user, job, "DAILY_TOTALS");
        JsonNode ready = run(user, id(job));

        assertThat(ready.get("notes").valueStream().map(JsonNode::stringValue))
                .contains("1 Workout mark was left out because a gym session is already logged that day.");
        JsonNode draft = draft(user, ready);
        assertThat(draft.get("days")).hasSize(3);
        assertThat(kinds(draft.get("days").get(0)))
                .containsExactly("FOOD", "MEASUREMENT", "MEASUREMENT", "MEASUREMENT", "ACTIVITY");
        JsonNode food =
                draft.get("days").get(0).get("items").get(0).get("entry").get("food");
        assertThat(food.get("carbsG").decimalValue()).isEqualByComparingTo("250");
        assertThat(food.get("sugarG").decimalValue()).isEqualByComparingTo("40");
        // The 4th's weigh-in is already there, and its Workout mark gives way to the gym session.
        assertThat(kinds(draft.get("days").get(1))).containsExactly("FOOD");
        // A weigh-in on a day with no food still comes in, and the sheet's 0 isn't taken as a day's food.
        assertThat(kinds(draft.get("days").get(2))).containsExactly("MEASUREMENT", "MEASUREMENT");
        assertThat(ready.get("notes").valueStream().map(JsonNode::stringValue))
                .contains(
                        "1 weight reading was left out because that day already has it.",
                        "1 weight reading from the file replaces a different one already logged, which is hidden"
                                + " when saved and comes back with Undo: 3 Mar 2025 (93.5 kg becomes 92.4).");

        // Saving hides the synced reading the sheet's replaces, and Undo brings it back.
        JsonNode committed = api.body(api.post("/api/v1/drafts/" + id(draft) + "/commit", user.accessToken(), null));
        assertThat(weights(user, "2025-03-03")).containsExactly("92.4");
        api.post(
                "/api/v1/changesets/" + committed.get("changesetId").stringValue() + "/undo", user.accessToken(), null);
        assertThat(weights(user, "2025-03-03")).containsExactly("93.5");
    }

    @Test
    void uploadingTheSameFileAgainReturnsTheSameImport() {
        TestUser user = Consents.consentedUser(api);
        JsonNode first = upload(user, "diet.csv", DIET_CSV, HttpStatus.OK);
        JsonNode again = upload(user, "diet copy.csv", DIET_CSV, HttpStatus.OK);

        assertThat(id(again)).isEqualTo(id(first));
        assertThat(api.body(api.get("/api/v1/imports", user.accessToken())).get("imports"))
                .hasSize(1);
    }

    @Test
    void reRunningAnImportAfterSavingItAddsNothing() {
        TestUser user = Consents.consentedUser(api);
        JsonNode job = upload(user, "diet.csv", DIET_CSV, HttpStatus.OK);
        setMapping(user, job, "DAILY_TOTALS");
        JsonNode ready = run(user, id(job));
        api.post("/api/v1/drafts/" + ready.get("draftId").stringValue() + "/commit", user.accessToken(), null);

        JsonNode again = run(user, id(job));
        assertThat(again.get("status").stringValue()).isEqualTo("READY");
        assertThat(again.get("draftId").isNull()).isTrue();
        assertThat(again.get("notes").valueStream().map(JsonNode::stringValue))
                .contains("3 days were already imported or waiting in a draft, and left out.")
                .anyMatch(n -> n.startsWith("Nothing new to import"));

        // A newer export of the same sheet brings in only the new day.
        String newer = DIET_CSV + "6/03/2025,2050,155,200,75,Muesli; burrito bowl; roast lamb,,,91.6,\n";
        JsonNode next = upload(user, "diet-newer.csv", newer, HttpStatus.OK);
        setMapping(user, next, "DAILY_TOTALS");
        JsonNode draft = draft(user, run(user, id(next)));
        assertThat(draft.get("days")).hasSize(1);
        assertThat(draft.get("days").get(0).get("date").stringValue()).isEqualTo("2025-03-06");
        assertThat(api.body(api.get("/api/v1/days/2025-03-03", user.accessToken()))
                        .get("entries"))
                .hasSize(4);
    }

    @Test
    void aGymGridsExercisesStartTrainsLibraryAndOnlyOnce() {
        TestUser user = Consents.consentedUser(api);
        String grid = String.join(
                "\n",
                ",Week 1,Week 2",
                "Push,,",
                "Machine decline press,70x8,72.5x8",
                "Cable flies flat,20x12,20x12",
                "Push volume,1060,1120",
                "Pull,,",
                "Iso lateral row,70x8,72.5x8",
                "Offset pull-ups,BWx6,BWx7");

        JsonNode job = upload(user, "gym.csv", grid, HttpStatus.OK);
        assertThat(job.get("status").stringValue()).isEqualTo("FAILED");
        assertThat(job.get("error").stringValue()).contains("Train's exercise library");
        JsonNode sessions = job.get("sheets").get(0).get("sessions");
        assertThat(sessions.valueStream().map(s -> s.get("name").stringValue())).containsExactly("Push", "Pull");

        String path = "/api/v1/imports/" + id(job) + "/gym-grid";
        JsonNode added = api.body(api.post(
                path,
                user.accessToken(),
                Map.of("sheet", job.get("sheets").get(0).get("name").stringValue())));
        assertThat(added.get("created").valueStream().map(e -> e.get("name").stringValue()))
                .containsExactlyInAnyOrder(
                        "Machine decline press", "Cable flies flat", "Iso lateral row", "Offset pull-ups");
        assertThat(api.body(api.get("/api/v1/exercises", user.accessToken())).toString())
                .contains("Iso lateral row");

        // Running it again matches what's there and adds nothing.
        JsonNode again = api.body(api.post(
                path,
                user.accessToken(),
                Map.of("sheet", job.get("sheets").get(0).get("name").stringValue())));
        assertThat(again.get("created")).isEmpty();
        assertThat(again.get("existing")).hasSize(4);

        assertThat(api.post(path, user.accessToken(), Map.of("sheet", "Not a sheet")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        TestUser other = Consents.consentedUser(api);
        assertThat(api.post(path, other.accessToken(), Map.of("sheet", "gym"))).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void anXlsxWorkbookIsReadAndItsGymGridIsLeftForTrain() throws IOException {
        TestUser user = Consents.consentedUser(api);

        JsonNode job = upload(user, "Diet.xlsx", dietWorkbook(), HttpStatus.OK);
        assertThat(job.get("kind").stringValue()).isEqualTo("XLSX");
        assertThat(job.get("sheet").stringValue()).isEqualTo("Diet");
        assertThat(job.get("sheets").valueStream().map(s -> s.get("name").stringValue()))
                .containsExactly("Diet", "Gym");
        assertThat(job.get("sheets").get(1).get("gymGrid").booleanValue()).isTrue();
        assertThat(job.get("notes").get(0).stringValue())
                .contains("\"Gym\" is a gym-block grid with 2 exercises in 1 session")
                .contains("Train's exercise library");
        JsonNode gymSessions = job.get("sheets").get(1).get("sessions");
        assertThat(gymSessions.get(0).get("name").stringValue()).isEqualTo("Gym");
        assertThat(gymSessions.get(0).get("exercises").valueStream().map(JsonNode::stringValue))
                .containsExactly("Squat", "Bench press");
        assertThat(job.get("sheets").get(0).get("sessions")).isEmpty();
        assertThat(job.get("headers").valueStream().map(JsonNode::stringValue))
                .containsExactly("Date", "Kcal", "Prot", "carbs", "FAT", "Notes", "Workout", "Alcohol (std)", "Weight");
        assertThat(job.get("preview").get(0).get(0).stringValue()).isEqualTo("2025-03-03");
        assertThat(job.get("preview").get(0).get(1).stringValue()).isEqualTo("2150");
        JsonNode mapping = job.get("mapping");
        assertThat(mapping.get("sheet").stringValue()).isEqualTo("Diet");
        assertThat(mapping.get("kcal").stringValue()).isEqualTo("Kcal");
        assertThat(mapping.get("proteinG").stringValue()).isEqualTo("Prot");
        assertThat(mapping.get("fatG").stringValue()).isEqualTo("FAT");
        assertThat(mapping.get("alcoholAs").stringValue()).isEqualTo("STD_DRINKS");

        setMapping(user, job, "DAILY_TOTALS");
        JsonNode draft = draft(user, run(user, id(job)));
        assertThat(draft.get("days")).hasSize(2);
        JsonNode total = draft.get("days").get(0).get("items").get(0).get("entry");
        assertThat(total.get("food").get("kcal").decimalValue()).isEqualByComparingTo("2150");
        assertThat(total.get("food").get("alcoholStd").decimalValue()).isEqualByComparingTo("2");
        assertThat(kinds(draft.get("days").get(0))).containsExactly("FOOD", "MEASUREMENT", "ACTIVITY");
    }

    @Test
    void claudeProposesAMappingFromTheHeadersAndSamples() {
        TestUser user = Consents.consentedUser(api);
        JsonNode job = upload(user, "my-food-log.csv", OTHER_CSV, HttpStatus.OK);
        assertThat(job.get("status").stringValue()).isEqualTo("NEEDS_MAPPING");
        assertThat(job.get("mapping").isNull()).isTrue();

        claude.enqueue("imports/propose_mapping", "imports/mapping_done");
        MvcTestResult result = api.post("/api/v1/imports/" + id(job) + "/propose-mapping", user.accessToken(), null);
        assertThat(result).hasStatusOk();
        JsonNode proposed = api.body(result);
        assertThat(proposed.get("status").stringValue()).isEqualTo("MAPPED");
        assertThat(proposed.get("mappingSource").stringValue()).isEqualTo("AI");
        JsonNode mapping = proposed.get("mapping");
        assertThat(mapping.get("dateColumn").stringValue()).isEqualTo("Logged on");
        assertThat(mapping.get("kcal").stringValue()).isEqualTo("Energy");
        assertThat(mapping.get("notes").stringValue()).isEqualTo("What I ate");
        assertThat(mapping.get("provenance").stringValue()).isEqualTo("ESTIMATED");
        assertThat(mapping.get("measurements").get(0).get("typeKey").stringValue())
                .isEqualTo("weight");
        assertThat(proposed.get("notes").get(0).stringValue()).startsWith("Claude: Each row is a day");

        // Claude saw the headers and sample rows marked as data, but not the file's name.
        String sent = request(0).get("messages").toString();
        assertThat(sent)
                .contains("imported_file")
                .contains("Logged on")
                .contains("Muesli; sushi; roast chicken")
                .doesNotContain("my-food-log");
        assertThat(request(0).get("tools").findValuesAsString("name"))
                .contains("propose_import_mapping", "add_import_items");

        // The person confirms it, and it comes in as daily totals.
        JsonNode confirmed = setMapping(user, proposed, "DAILY_TOTALS");
        assertThat(confirmed.get("mappingSource").stringValue()).isEqualTo("AI");
        JsonNode draft = draft(user, run(user, id(job)));
        assertThat(draft.get("days")).hasSize(2);
        assertThat(kinds(draft.get("days").get(0))).containsExactly("FOOD", "MEASUREMENT", "ACTIVITY");
        assertThat(draft.get("days")
                        .get(0)
                        .get("items")
                        .get(0)
                        .get("entry")
                        .get("provenance")
                        .stringValue())
                .isEqualTo("ESTIMATED");
        assertThat(draft.get("days")
                        .get(0)
                        .get("items")
                        .get(2)
                        .get("entry")
                        .get("activity")
                        .get("type")
                        .stringValue())
                .isEqualTo("walk");
    }

    @Test
    void itemisingShowsTheCostFirstThenClaudeItemisesInTheBackground() {
        TestUser user = Consents.consentedUser(api);
        JsonNode job = upload(user, "diet.csv", DIET_CSV, HttpStatus.OK);

        JsonNode mapped = setMapping(user, job, "ITEMISED");
        JsonNode estimate = mapped.get("estimate");
        assertThat(estimate.get("model").stringValue()).isEqualTo("claude-sonnet-5-5");
        assertThat(estimate.get("days").intValue()).isEqualTo(3);
        assertThat(estimate.get("inputTokens").longValue()).isPositive();
        assertThat(estimate.get("outputTokens").longValue()).isPositive();
        assertThat(estimate.get("costAud").decimalValue()).isPositive();
        assertThat(claude.requests()).as("nothing runs before it's asked to").isEmpty();

        claude.enqueue("imports/itemise_days", Map.of("day1", "2025-03-03", "day2", "2025-03-04"))
                .enqueue("imports/itemise_done");
        JsonNode queued = run(user, id(job));
        assertThat(queued.get("status").stringValue()).isIn("QUEUED", "RUNNING", "READY");
        JsonNode ready = await(user, id(job));
        assertThat(ready.get("progress").get("daysTotal").intValue()).isEqualTo(3);
        assertThat(ready.get("progress").get("daysDone").intValue()).isEqualTo(3);
        assertThat(ready.get("notes").valueStream().map(JsonNode::stringValue))
                .contains("1 day wasn't itemised from the notes, so the sheet's daily total came in instead.");

        JsonNode draft = draft(user, ready);
        assertThat(draft.get("conversationId").isString()).isTrue();
        JsonNode first = draft.get("days").get(0);
        assertThat(kinds(first)).containsExactly("FOOD", "FOOD", "FOOD", "MEASUREMENT", "MEASUREMENT", "ACTIVITY");
        JsonNode porridge = first.get("items").get(0).get("entry");
        assertThat(porridge.get("description").stringValue()).isEqualTo("Porridge with berries");
        assertThat(porridge.get("provenance").stringValue()).isEqualTo("ESTIMATED");
        assertThat(porridge.get("food").get("mealSlot").stringValue()).isEqualTo("BREAKFAST");
        assertThat(first.get("items")
                        .get(2)
                        .get("entry")
                        .get("food")
                        .get("alcoholStd")
                        .decimalValue())
                .isEqualByComparingTo("1.2");
        assertThat(first.get("items").findValuesAsString("sourceRef"))
                .hasSize(6)
                .containsOnly(first.get("items").get(0).get("sourceRef").stringValue());
        assertThat(kinds(draft.get("days").get(1))).containsExactly("FOOD", "ACTIVITY", "MEASUREMENT");
        JsonNode third = draft.get("days").get(2);
        assertThat(third.get("items").get(0).get("entry").get("description").stringValue())
                .isEqualTo("Daily total (imported)");

        // One batch, sent as data, through the import_map task, and in the usage ledger.
        assertThat(claude.requests()).hasSize(2);
        String sent = request(0).get("messages").toString();
        assertThat(sent).contains("imported_days").contains("2025-03-05").contains("Protein shake; tuna wrap");
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.usage_ledger where user_id = ? and task = 'import_map'",
                                Integer.class,
                                user.id()))
                .isEqualTo(2);

        // The file, its rows and what was staged are encrypted with the person's key (SPEC FR-KEY-01).
        for (Object stored : ownerJdbc()
                .queryForMap("select file_name, rows, staged from app.import_job where id = ?::uuid", id(job))
                .values()) {
            assertThat(((byte[]) stored)[0]).isEqualTo((byte) 1);
            assertThat(new String((byte[]) stored, java.nio.charset.StandardCharsets.ISO_8859_1))
                    .doesNotContain("tuna");
        }

        // Running it again while the draft is open adds nothing and calls nobody.
        JsonNode again = run(user, id(job));
        assertThat(again.get("status").stringValue()).isEqualTo("READY");
        assertThat(again.get("draftId").isNull()).isTrue();
        assertThat(claude.requests()).hasSize(2);
    }

    @Test
    void textDiaryNotesAreReadAsDatedDaysAndItemised() {
        TestUser user = Consents.consentedUser(api);
        JsonNode job = upload(user, "diary.txt", DIARY, HttpStatus.OK);
        assertThat(job.get("kind").stringValue()).isEqualTo("TEXT");
        assertThat(job.get("status").stringValue()).isEqualTo("MAPPED");
        assertThat(job.get("headers").valueStream().map(JsonNode::stringValue)).containsExactly("Date", "Notes");
        assertThat(job.get("preview").get(0).get(0).stringValue()).isEqualTo("2025-03-03");
        assertThat(job.get("preview").get(0).get(1).stringValue())
                .isEqualTo("Porridge and berries for breakfast. Chicken salad for lunch.\nA beer with dinner.");
        assertThat(job.get("preview").get(1).get(1).stringValue()).isEqualTo("eggs on toast, then a 40 minute walk.");
        assertThat(job.get("notes").get(0).stringValue()).isEqualTo("1 line before the first date was left out.");

        // Text has no totals to bring in, so it needs Claude.
        assertThat(api.post(
                        "/api/v1/imports/" + id(job) + "/mapping",
                        user.accessToken(),
                        Map.of("mapping", job.get("mapping"), "mode", "DAILY_TOTALS")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        JsonNode mapped = setMapping(user, job, "ITEMISED");
        assertThat(mapped.get("estimate").get("days").intValue()).isEqualTo(2);

        claude.enqueue("imports/itemise_days", Map.of("day1", "2025-03-03", "day2", "2025-03-04"))
                .enqueue("imports/itemise_done");
        run(user, id(job));
        JsonNode draft = draft(user, await(user, id(job)));
        assertThat(draft.get("days")).hasSize(2);
        assertThat(kinds(draft.get("days").get(0))).containsExactly("FOOD", "FOOD", "FOOD");
        assertThat(kinds(draft.get("days").get(1))).containsExactly("FOOD", "ACTIVITY");
    }

    @Test
    void anImportIsOnlyItsOwnersAndAnotherUserGetsTheirOwn() {
        TestUser owner = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        JsonNode job = upload(owner, "diet.csv", DIET_CSV, HttpStatus.OK);

        assertThat(api.get("/api/v1/imports/" + id(job), other.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.get("/api/v1/imports/" + id(job) + "/rows", other.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.post(
                        "/api/v1/imports/" + id(job) + "/mapping",
                        other.accessToken(),
                        Map.of("mapping", job.get("mapping"), "mode", "DAILY_TOTALS")))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.post("/api/v1/imports/" + id(job) + "/run", other.accessToken(), null))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.body(api.get("/api/v1/imports", other.accessToken())).get("imports"))
                .isEmpty();

        JsonNode theirs = upload(other, "diet.csv", DIET_CSV, HttpStatus.OK);
        assertThat(id(theirs)).isNotEqualTo(id(job));
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.import_job where user_id in (?, ?)",
                                Integer.class,
                                owner.id(),
                                other.id()))
                .isEqualTo(2);
    }

    @Test
    void filesAreLimitedInSizeAndType() {
        TestUser user = Consents.consentedUser(api);

        byte[] big = new byte[10 * 1024 * 1024 + 1];
        java.util.Arrays.fill(big, (byte) 'a');
        assertThat(upload(user, "big.csv", big)).hasStatus(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(upload(user, "notes.pdf", "%PDF-1.7".getBytes(StandardCharsets.UTF_8)))
                .hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(upload(user, "old.xls", new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0}))
                .hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(upload(user, "fake.xlsx", DIET_CSV.getBytes(StandardCharsets.UTF_8)))
                .hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(upload(user, "empty.csv", new byte[0])).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(upload(user, "binary.txt", new byte[] {0, 1, 2, (byte) 0xFF}))
                .hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(api.body(api.get("/api/v1/imports", user.accessToken())).get("imports"))
                .isEmpty();
    }

    // --- Helpers ---

    private MvcTestResult upload(TestUser user, String name, byte[] content) {
        return mvc.post()
                .uri("/api/v1/imports")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken())
                .multipart()
                .file(new MockMultipartFile("file", name, "application/octet-stream", content))
                .exchange();
    }

    private JsonNode upload(TestUser user, String name, String content, HttpStatus status) {
        return upload(user, name, content.getBytes(StandardCharsets.UTF_8), status);
    }

    private JsonNode upload(TestUser user, String name, byte[] content, HttpStatus status) {
        MvcTestResult result = upload(user, name, content);
        assertThat(result).hasStatus(status);
        return api.body(result);
    }

    private JsonNode setMapping(TestUser user, JsonNode job, String mode) {
        MvcTestResult result = api.post(
                "/api/v1/imports/" + id(job) + "/mapping",
                user.accessToken(),
                Map.of("mapping", job.get("mapping"), "mode", mode));
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private JsonNode run(TestUser user, String id) {
        MvcTestResult result = api.post("/api/v1/imports/" + id + "/run", user.accessToken(), null);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    /** Waits for a background run to finish. */
    private JsonNode await(TestUser user, String id) {
        long deadline = System.currentTimeMillis() + 30_000;
        while (true) {
            JsonNode job = api.body(api.get("/api/v1/imports/" + id, user.accessToken()));
            String status = job.get("status").stringValue();
            if (status.equals("READY")) {
                return job;
            }
            if (status.equals("FAILED")) {
                fail("The import failed: " + job.get("error"));
            }
            if (System.currentTimeMillis() > deadline) {
                fail("The import is still " + status);
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("Interrupted");
            }
        }
    }

    private JsonNode draft(TestUser user, JsonNode job) {
        assertThat(job.get("draftId").isString()).as("the import has a draft").isTrue();
        return api.body(api.get("/api/v1/drafts/" + job.get("draftId").stringValue(), user.accessToken()));
    }

    /** The day's weigh-ins that count: not deleted, and not excluded by an override. */
    private List<String> weights(TestUser user, String day) {
        return api.body(api.get("/api/v1/days/" + day, user.accessToken()))
                .get("entries")
                .valueStream()
                .filter(e -> e.get("kind").stringValue().equals("MEASUREMENT")
                        && e.get("measurement").get("typeKey").stringValue().equals("weight")
                        && !e.get("excluded").booleanValue())
                .map(e -> e.get("measurement")
                        .get("value")
                        .decimalValue()
                        .stripTrailingZeros()
                        .toPlainString())
                .toList();
    }

    private static List<String> kinds(JsonNode day) {
        return day.get("items")
                .valueStream()
                .map(i -> i.get("entry").get("kind").stringValue())
                .toList();
    }

    private static String id(JsonNode node) {
        return node.get("id").stringValue();
    }

    private JsonNode request(int index) {
        try {
            return json.readTree(ObjectMappers.jsonMapper()
                    .writeValueAsString(claude.requests().get(index)._body()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The Diet sheet as a workbook, with a title row, real dates and numbers, and a gym grid. */
    private static byte[] dietWorkbook() throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle date = workbook.createCellStyle();
            date.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("d/m/yyyy"));
            Sheet diet = workbook.createSheet("Diet");
            diet.createRow(0).createCell(0).setCellValue("Diet log (synthetic)");
            List<String> headers =
                    List.of("Date", "Kcal", "Prot", "carbs", "FAT", "Notes", "Workout", "Alcohol (std)", "Weight");
            Row header = diet.createRow(1);
            for (int i = 0; i < headers.size(); i++) {
                header.createCell(i).setCellValue(headers.get(i));
            }
            Object[][] days = {
                {LocalDate.of(2025, 3, 3), 2150, 160, 210, 70, "Oats; chicken salad; salmon", "x", 2, 92.4},
                {LocalDate.of(2025, 3, 4), 2300, 150, 240, 80, "Eggs; sandwich; pasta", "", 0, null}
            };
            for (int r = 0; r < days.length; r++) {
                Row row = diet.createRow(r + 2);
                for (int c = 0; c < days[r].length; c++) {
                    Object v = days[r][c];
                    if (v instanceof LocalDate d) {
                        row.createCell(c).setCellValue(d);
                        row.getCell(c).setCellStyle(date);
                    } else if (v instanceof Number n) {
                        row.createCell(c).setCellValue(n.doubleValue());
                    } else if (v instanceof String s && !s.isEmpty()) {
                        row.createCell(c).setCellValue(s);
                    }
                }
            }
            Sheet gym = workbook.createSheet("Gym");
            String[][] grid = {
                {"", "Week 1", "Week 2", "Week 3"},
                {"Squat", "100x5", "102.5x5", "105x5"},
                {"Bench press", "80x8", "82.5x8", "85x6"}
            };
            for (int r = 0; r < grid.length; r++) {
                Row row = gym.createRow(r);
                for (int c = 0; c < grid[r].length; c++) {
                    row.createCell(c).setCellValue(grid[r][c]);
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }
}
