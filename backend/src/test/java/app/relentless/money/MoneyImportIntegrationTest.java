package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Bank files through the API (FR-MON-06): a draft to review, saved as one changeset that Undo takes
 * back, overlapping files never doubling up, and the mapping kept for the next file of its shape.
 * Every payee and figure is made up.
 */
class MoneyImportIntegrationTest extends IntegrationTest {

    private static final String MONEY = "/api/v1/money";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Test
    void aFileIsReviewedSavedAndUndoneWhole() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        UUID account = account(user, "Everyday", "everyday");
        LocalDate day = LocalDate.now(ZoneOffset.UTC).minusDays(5);

        JsonNode draft = upload(user, "export.csv", csv(day), account);
        assertThat(draft.get("status").stringValue()).isEqualTo("DRAFT");
        assertThat(draft.get("accountMatchedBy").stringValue()).isEqualTo("CHOSEN");
        assertThat(draft.get("newRecords").intValue()).isEqualTo(3);
        assertThat(draft.get("outCents").longValue()).isEqualTo(1_670);
        assertThat(draft.get("inCents").longValue()).isEqualTo(210_000);
        assertThat(draft.get("statementBalanceCents").longValue()).isEqualTo(148_820);
        assertThat(draft.get("rows").get(0).get("description").stringValue()).isEqualTo("CORNER BAKERY Card ··9010");
        // Nothing is saved until the draft is.
        assertThat(records(user, day)).isZero();

        JsonNode saved = api.body(api.post(MONEY + "/imports/" + id(draft) + "/commit", user.accessToken(), null));
        assertThat(saved.get("status").stringValue()).isEqualTo("SAVED");
        assertThat(records(user, day)).isEqualTo(3);
        JsonNode accounts =
                api.body(api.get(MONEY + "/accounts", user.accessToken())).get("accounts");
        assertThat(accounts.get(0).get("coveredTo").stringValue())
                .isEqualTo(day.plusDays(1).toString());
        assertThat(accounts.get(0).get("balanceCents").longValue()).isEqualTo(148_820);

        assertThat(api.post(
                        "/api/v1/changesets/" + saved.get("changesetId").stringValue() + "/undo",
                        user.accessToken(),
                        null))
                .hasStatusOk();
        assertThat(records(user, day)).isZero();
        accounts = api.body(api.get(MONEY + "/accounts", user.accessToken())).get("accounts");
        assertThat(accounts.get(0).get("coveredTo").isNull()).isTrue();
        assertThat(accounts.get(0).get("balanceCents").isNull()).isTrue();
    }

    @Test
    void anOverlappingFileAddsOnlyWhatsNewAndUsesTheSavedMapping() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        UUID account = account(user, "Everyday", "everyday");
        LocalDate day = LocalDate.now(ZoneOffset.UTC).minusDays(5);
        JsonNode first = upload(user, "export.csv", csv(day), account);
        api.post(MONEY + "/imports/" + id(first) + "/commit", user.accessToken(), null);

        String later = "Bank Account,Date,Narrative,Debit Amount,Credit Amount,Balance\n"
                + "000000111122," + DAY.format(day.plusDays(2)) + ",GROCER,30.00,,1458.20\n"
                + csvRows(day);
        JsonNode second = upload(user, "export2.csv", later, null);
        assertThat(second.get("accountId").stringValue()).isEqualTo(account.toString());
        assertThat(second.get("accountMatchedBy").stringValue()).isEqualTo("MAPPING");
        assertThat(second.get("mappingSaved").booleanValue()).isTrue();
        assertThat(second.get("newRecords").intValue()).isEqualTo(1);
        assertThat(second.get("duplicates").intValue()).isEqualTo(3);
        api.post(MONEY + "/imports/" + id(second) + "/commit", user.accessToken(), null);
        assertThat(records(user, day)).isEqualTo(4);
    }

    @Test
    void aFileThatLeavesAGapDoesntMoveTheAccountsLoadedDay() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        UUID account = account(user, "Everyday", "everyday");
        LocalDate day = LocalDate.now(ZoneOffset.UTC).minusDays(30);
        JsonNode first = upload(user, "a.csv", csv(day), account);
        api.post(MONEY + "/imports/" + id(first) + "/commit", user.accessToken(), null);

        JsonNode gap = upload(user, "b.csv", csv(day.plusDays(10)), account);
        assertThat(gap.get("notes").toString()).contains("Nothing is loaded from");
        api.post(MONEY + "/imports/" + id(gap) + "/commit", user.accessToken(), null);
        JsonNode accounts =
                api.body(api.get(MONEY + "/accounts", user.accessToken())).get("accounts");
        assertThat(accounts.get(0).get("coveredTo").stringValue())
                .isEqualTo(day.plusDays(1).toString());
    }

    @Test
    void aDraftCanBeThrownAwayAndIsOnlyItsOwners() {
        TestUser user = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        turnOn(user);
        turnOn(other);
        JsonNode draft =
                upload(user, "export.csv", csv(LocalDate.now(ZoneOffset.UTC).minusDays(3)), null);
        assertThat(draft.get("accountId").isNull()).isTrue();
        assertThat(api.post(MONEY + "/imports/" + id(draft) + "/commit", user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(api.get(MONEY + "/imports/" + id(draft), other.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.delete(MONEY + "/imports/" + id(draft), user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(api.get(MONEY + "/imports/" + id(draft), user.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void aMappingCanBeCorrected() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        UUID card = account(user, "Card", "credit_card");
        LocalDate day = LocalDate.now(ZoneOffset.UTC).minusDays(4);
        // A card file showing spending as positive.
        String file = "Date,Amount,Details\n" + DAY.format(day) + ",25.00,CINEMA\n";
        JsonNode draft = upload(user, "card.csv", file, card);
        assertThat(draft.get("inCents").longValue()).isEqualTo(2_500);
        Map<String, Object> mapping = Map.of(
                "header",
                true,
                "dateColumn",
                0,
                "dateFormat",
                "d/M/uuuu",
                "amountColumn",
                1,
                "descriptionColumns",
                java.util.List.of(2),
                "negate",
                true);
        JsonNode fixed =
                api.body(api.patch(MONEY + "/imports/" + id(draft), user.accessToken(), Map.of("mapping", mapping)));
        assertThat(fixed.get("outCents").longValue()).isEqualTo(2_500);
        assertThat(fixed.get("inCents").longValue()).isZero();
    }

    // --- Helpers ---

    private static String csv(LocalDate day) {
        return "Bank Account,Date,Narrative,Debit Amount,Credit Amount,Balance\n" + csvRows(day);
    }

    private static String csvRows(LocalDate day) {
        return "000000111122," + DAY.format(day.plusDays(1)) + ",CORNER BAKERY Card 4000123456789010,12.50,,1488.20\n"
                + "000000111122," + DAY.format(day) + ",PAY,,2100.00,1500.70\n"
                + "000000111122," + DAY.format(day) + ",BUS,4.20,,-599.30\n";
    }

    private JsonNode upload(TestUser user, String name, String content, UUID account) {
        MvcTestResult result = mvc.post()
                .uri(MONEY + "/imports" + (account == null ? "" : "?accountId=" + account))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken())
                .multipart()
                .file(new MockMultipartFile("file", name, "text/csv", content.getBytes(StandardCharsets.UTF_8)))
                .exchange();
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private int records(TestUser user, LocalDate day) {
        return api.body(api.get(
                        MONEY + "/transactions?from=" + day.minusDays(1) + "&to=" + day.plusDays(5),
                        user.accessToken()))
                .get("transactions")
                .size();
    }

    private void turnOn(TestUser user) {
        assertThat(api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true)))
                .hasStatusOk();
    }

    private UUID account(TestUser user, String name, String kind) {
        JsonNode a = api.body(api.post(MONEY + "/accounts", user.accessToken(), Map.of("name", name, "kind", kind)));
        return UUID.fromString(a.get("id").stringValue());
    }

    private static String id(JsonNode node) {
        return node.get("id").stringValue();
    }
}
