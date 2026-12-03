package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.money.MoneyFigures.Acct;
import app.relentless.money.MoneyFigures.Cat;
import app.relentless.money.MoneyFigures.Reading;
import app.relentless.money.MoneyFigures.Totals;
import app.relentless.money.MoneyFigures.Txn;
import app.relentless.money.MoneyStarters.CategoryKind;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Money figures by code, in whole cents, with nothing estimated (FR-MON-03, FR-MON-08, FR-MON-09). Made-up figures. */
class MoneyFiguresTest {

    private static final LocalDate FROM = LocalDate.of(2026, 11, 15);
    private static final LocalDate TO = LocalDate.of(2026, 12, 14);
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    private final Cat food = new Cat(UUID.randomUUID(), null, CategoryKind.SPENDING);
    private final Cat snacks = new Cat(UUID.randomUUID(), food.id(), CategoryKind.SPENDING);
    private final Cat pay = new Cat(UUID.randomUUID(), null, CategoryKind.INCOME);
    private final Cat moves = new Cat(UUID.randomUUID(), null, CategoryKind.TRANSFER);
    private final List<Cat> cats = List.of(food, snacks, pay, moves);

    private static Txn txn(LocalDate on, long cents, Cat cat) {
        return new Txn(ACCOUNT, on, cents, cat == null ? null : cat.id(), false);
    }

    @Test
    void spendingIsMoneyOutOfSpendingCategoriesLessRefunds() {
        Totals t = MoneyFigures.totals(
                List.of(
                        txn(FROM, -12_345, food),
                        txn(FROM.plusDays(1), -1_000, snacks),
                        txn(FROM.plusDays(2), 2_345, food),
                        txn(FROM.plusDays(3), 400_000, pay)),
                cats,
                FROM,
                TO);
        assertThat(t.spentCents()).isEqualTo(11_000);
        assertThat(t.inCents()).isEqualTo(400_000);
        assertThat(t.savedCents()).isEqualTo(389_000);
        // A parent's figure holds its children's.
        assertThat(t.byCategory()).containsEntry(food.id(), 11_000L).containsEntry(snacks.id(), 1_000L);
    }

    @Test
    void movingYourOwnMoneyIsNeitherSpendingNorIncome() {
        Totals t = MoneyFigures.totals(
                List.of(
                        txn(FROM, -50_000, moves),
                        new Txn(ACCOUNT, FROM, -30_000, null, true),
                        new Txn(OTHER, FROM, 30_000, null, true)),
                cats,
                FROM,
                TO);
        assertThat(t.spentCents()).isZero();
        assertThat(t.inCents()).isZero();
    }

    @Test
    void uncategorisedMoneyOutIsSpendingAndCountedApart() {
        Totals t = MoneyFigures.totals(List.of(txn(FROM, -700, null), txn(FROM, 900, null)), cats, FROM, TO);
        assertThat(t.spentCents()).isEqualTo(700);
        assertThat(t.uncategorisedCents()).isEqualTo(700);
        assertThat(t.inCents()).isEqualTo(900);
    }

    @Test
    void recordsOutsideThePeriodDontCount() {
        Totals t = MoneyFigures.totals(
                List.of(txn(FROM.minusDays(1), -100, food), txn(TO.plusDays(1), -100, food)), cats, FROM, TO);
        assertThat(t.spentCents()).isZero();
        assertThat(t.byCategory()).isEmpty();
    }

    @Test
    void judgedOnlyToTheLastDayEveryAccountIsCoveredFor() {
        LocalDate today = LocalDate.of(2026, 12, 3);
        Acct everyday = new Acct(ACCOUNT, false, LocalDate.of(2026, 11, 24), null, null);
        Acct cash = new Acct(OTHER, true, null, null, null);
        assertThat(MoneyFigures.judgedTo(List.of(everyday, cash), today)).isEqualTo(LocalDate.of(2026, 11, 24));
        assertThat(MoneyFigures.judgedTo(List.of(cash), today)).isEqualTo(today);
        // An account never loaded holds the figure back: nothing can be judged, never a low spend.
        Acct never = new Acct(UUID.randomUUID(), false, null, null, null);
        assertThat(MoneyFigures.judgedTo(List.of(everyday, never), today)).isNull();
    }

    @Test
    void aBalanceIsCarriedFromTheLatestRealReading() {
        Acct acct = new Acct(ACCOUNT, false, null, 100_000L, LocalDate.of(2026, 11, 1));
        List<Txn> txns = List.of(
                txn(LocalDate.of(2026, 11, 10), -5_000, food),
                txn(LocalDate.of(2026, 11, 20), -2_000, food),
                new Txn(OTHER, LocalDate.of(2026, 11, 21), -9_999, null, false));
        // From the opening balance.
        assertThat(MoneyFigures.balance(acct, List.of(), txns, LocalDate.of(2026, 11, 30)))
                .isEqualTo(93_000L);
        // A reading wins over the opening balance, and only later records move it.
        List<Reading> readings = List.of(new Reading(ACCOUNT, LocalDate.of(2026, 11, 15), 50_000));
        assertThat(MoneyFigures.balance(acct, readings, txns, LocalDate.of(2026, 11, 30)))
                .isEqualTo(48_000L);
        // Before the opening balance there's nothing to carry.
        assertThat(MoneyFigures.balance(acct, List.of(), txns, LocalDate.of(2026, 10, 30)))
                .isNull();
    }

    @Test
    void anAccountWithNoReadingAndNoOpeningBalanceHasNoBalance() {
        Acct acct = new Acct(ACCOUNT, false, LocalDate.of(2026, 11, 30), null, null);
        assertThat(MoneyFigures.balance(acct, List.of(), List.of(txn(FROM, -100, food)), TO))
                .isNull();
    }

    @Test
    void aUsualMonthIsTheMedian() {
        assertThat(MoneyFigures.median(List.of(300L, 100L, 200L))).isEqualTo(200);
        assertThat(MoneyFigures.median(List.of(100L, 300L))).isEqualTo(200);
        assertThat(MoneyFigures.median(List.of())).isZero();
    }
}
