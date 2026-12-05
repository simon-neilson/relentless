package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.money.MoneyFiles.CsvMapping;
import app.relentless.money.MoneyFiles.Format;
import app.relentless.money.MoneyFiles.Parsed;
import app.relentless.money.MoneyFiles.Row;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Bank files read in code (FR-MON-06). Every account, payee and figure here is made up. */
class MoneyFilesTest {

    private static final String OFX = """
            OFXHEADER:100
            DATA:OFXSGML
            VERSION:102

            <OFX>
            <BANKMSGSRSV1><STMTTRNRS><STMTRS>
            <CURDEF>AUD
            <BANKACCTFROM><BANKID>000000<ACCTID>11112222<ACCTTYPE>CHECKING</BANKACCTFROM>
            <BANKTRANLIST>
            <DTSTART>20261101
            <DTEND>20261130
            <STMTTRN>
            <TRNTYPE>DEBIT
            <DTPOSTED>20261103120000[+10:EST]
            <TRNAMT>-12.50
            <FITID>A-1
            <NAME>CORNER BAKERY
            <MEMO>CARD 4000123456789010
            </STMTTRN>
            <STMTTRN>
            <TRNTYPE>CREDIT
            <DTPOSTED>20261115
            <TRNAMT>2100.00
            <FITID>A-2
            <NAME>PAY &amp; BONUS
            </STMTTRN>
            </BANKTRANLIST>
            <LEDGERBAL><BALAMT>1520.40<DTASOF>20261130</LEDGERBAL>
            </STMTRS></STMTTRNRS></BANKMSGSRSV1>
            </OFX>
            """;

    @Test
    void anOfxFileNeedsNoMapping() {
        Parsed p = MoneyFiles.parse(OFX, null);
        assertThat(p.format()).isEqualTo(Format.OFX);
        assertThat(p.rows())
                .extracting(Row::on, Row::cents, Row::sourceId)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(LocalDate.of(2026, 11, 3), -1_250L, "ofx:A-1"),
                        org.assertj.core.groups.Tuple.tuple(LocalDate.of(2026, 11, 15), 210_000L, "ofx:A-2"));
        assertThat(p.rows().get(1).description()).isEqualTo("PAY & BONUS");
        assertThat(p.statement()).isEqualTo(new MoneyFiles.Statement(LocalDate.of(2026, 11, 30), 152_040L));
        assertThat(p.periodEnd()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(p.accountLast4()).isEqualTo("2222");
    }

    @Test
    void aLargeOddFileIsReadQuickly() {
        String odd = "OFXHEADER:100\n<OFX>" + "<BANKTRANLIST>a<LEDGERBAL>a<STMTTRN>a".repeat(100_000)
                + "<<<<".repeat(50_000);
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(5), () -> {
            Parsed p = MoneyFiles.parse(odd, null);
            assertThat(p.rows()).isEmpty();
            assertThat(p.unreadable()).isEqualTo(100_000);
        });
    }

    @Test
    void aQifFileReadsDayFirstDates() {
        String qif = """
                !Type:Bank
                D25/11/2026
                T-1,234.56
                PRENT
                ^
                D3/12'26
                T45.00
                PREFUND
                MSHOP
                ^
                """;
        Parsed p = MoneyFiles.parse(qif, null);
        assertThat(p.format()).isEqualTo(Format.QIF);
        assertThat(p.rows()).extracting(Row::on).containsExactly(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 12, 3));
        assertThat(p.rows()).extracting(Row::cents).containsExactly(-123_456L, 4_500L);
        assertThat(p.rows().get(1).description()).isEqualTo("REFUND SHOP");
    }

    @Test
    void aCsvWithMoneyOutAndInColumnsIsMatchedFromItsHeader() {
        String csv = """
                Bank Account,Date,Narrative,Debit Amount,Credit Amount,Balance,Categories,Serial
                000000111122,02/12/2026,"CORNER BAKERY, TOWN",12.50,,1488.20,OTHER,
                000000111122,01/12/2026,PAY,,2100.00,1500.70,INCOME,
                000000111122,01/12/2026,BUS,4.20,,-599.30,OTHER,
                """;
        Parsed p = MoneyFiles.parse(csv, null);
        CsvMapping m = p.mapping();
        assertThat(m).isNotNull();
        assertThat(m.header()).isTrue();
        assertThat(m.date()).isEqualTo(1);
        assertThat(m.dateFormat()).isEqualTo("d/M/uuuu");
        assertThat(m.moneyOut()).isEqualTo(3);
        assertThat(m.moneyIn()).isEqualTo(4);
        assertThat(m.balance()).isEqualTo(5);
        assertThat(m.description()).containsExactly(2);
        assertThat(p.rows()).extracting(Row::cents).containsExactly(-1_250L, 210_000L, -420L);
        assertThat(p.rows().getFirst().description()).isEqualTo("CORNER BAKERY, TOWN");
        // Newest first, so the first row on the last day holds that day's closing balance.
        assertThat(p.statement()).isEqualTo(new MoneyFiles.Statement(LocalDate.of(2026, 12, 2), 148_820L));
        // Long numbers in the sample are masked before anything is shown.
        assertThat(p.sample().getFirst().getFirst()).isEqualTo("··1122");
    }

    @Test
    void aCsvWithNoHeaderIsMatchedFromItsRows() {
        String csv = """
                03/11/2026,-12.50,"CORNER BAKERY",+1487.50
                05/11/2026,+2100.00,"PAY",+3587.50
                """;
        Parsed p = MoneyFiles.parse(csv, null);
        CsvMapping m = p.mapping();
        assertThat(m).isNotNull();
        assertThat(m.header()).isFalse();
        assertThat(m.amount()).isEqualTo(1);
        assertThat(m.balance()).isEqualTo(3);
        assertThat(m.description()).containsExactly(2);
        assertThat(p.rows()).extracting(Row::cents).containsExactly(-1_250L, 210_000L);
        assertThat(p.statement()).isEqualTo(new MoneyFiles.Statement(LocalDate.of(2026, 11, 5), 358_750L));
    }

    @Test
    void monthFirstDatesAreFoundWhenDayFirstCantRead() {
        assertThat(MoneyFiles.dateFormat(List.of("11/25/2026", "12/01/2026"))).isEqualTo("M/d/uuuu");
        assertThat(MoneyFiles.dateFormat(List.of("3/4/2026"))).isEqualTo("d/M/uuuu");
        assertThat(MoneyFiles.dateFormat(List.of("25 Nov 2026", "1 Dec 2026"))).isEqualTo("d MMM uuuu");
        assertThat(MoneyFiles.dateFormat(List.of("2026-11-25T10:00:00"))).isEqualTo("uuuu-M-d");
        assertThat(MoneyFiles.dateFormat(List.of("someday"))).isNull();
    }

    @Test
    void amountsAreExactCents() {
        assertThat(MoneyFiles.cents("$1,234.56")).isEqualTo(123_456L);
        assertThat(MoneyFiles.cents("(12.50)")).isEqualTo(-1_250L);
        assertThat(MoneyFiles.cents("12.50 DR")).isEqualTo(-1_250L);
        assertThat(MoneyFiles.cents("12.50CR")).isEqualTo(1_250L);
        assertThat(MoneyFiles.cents("AUD 7")).isEqualTo(700L);
        assertThat(MoneyFiles.cents("12.5-")).isEqualTo(-1_250L);
        assertThat(MoneyFiles.cents("1.234")).isNull();
        assertThat(MoneyFiles.cents("abc")).isNull();
    }

    @Test
    void twoRecordsAlikeOnOneDayBothStayAndKeepTheirIdsWhenLoadedAgain() {
        String csv = """
                Date,Amount,Description
                01/12/2026,-3.00,COFFEE
                01/12/2026,-3.00,COFFEE
                """;
        Parsed first = MoneyFiles.parse(csv, null);
        assertThat(first.rows()).hasSize(2);
        assertThat(first.rows().get(0).sourceId())
                .isNotEqualTo(first.rows().get(1).sourceId());
        Parsed again = MoneyFiles.parse(csv, null);
        assertThat(again.rows())
                .extracting(Row::sourceId)
                .isEqualTo(first.rows().stream().map(Row::sourceId).toList());
        assertThat(first.signature()).isEqualTo(again.signature()).hasSize(32);
    }

    @Test
    void aRowWhoseDateOrAmountCantBeReadIsCountedNotGuessed() {
        String csv = """
                Date,Amount,Description
                01/12/2026,-3.00,COFFEE
                pending,-9.00,NOT YET
                02/12/2026,,NOTHING
                """;
        Parsed p = MoneyFiles.parse(csv, null);
        assertThat(p.rows()).hasSize(1);
        assertThat(p.unreadable()).isEqualTo(2);
    }

    @Test
    void cleanDescriptionsKeepThePayee() {
        assertThat(MoneyDescriptions.clean("CORNER BAKERY TOWN Card 4000123456789010 Value Date: 01/12/2026"))
                .isEqualTo("CORNER BAKERY TOWN Card ··9010");
        assertThat(MoneyDescriptions.clean("PAYMENT TO LANDLORD REF 99AB1234")).isEqualTo("PAYMENT TO LANDLORD");
        assertThat(MoneyDescriptions.clean("12/01")).isEqualTo("12/01");
    }
}
