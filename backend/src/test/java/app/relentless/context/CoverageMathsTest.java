package app.relentless.context;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.CoverageMaths.Tally;
import org.junit.jupiter.api.Test;

/** How the coverage figure is worked out (FR-INT-05). */
class CoverageMathsTest {

    private final CoverageMaths maths = new CoverageMaths(2, 1, 0.5);

    @Test
    void aCoreItemWeighsTwiceAUsefulOne() {
        Tally oneCoreOfTwoItems = maths.tally(Importance.CORE, CoverageStatus.COVERED)
                .plus(maths.tally(Importance.USEFUL, CoverageStatus.NOT_COVERED));
        Tally oneUsefulOfTwoItems = maths.tally(Importance.CORE, CoverageStatus.NOT_COVERED)
                .plus(maths.tally(Importance.USEFUL, CoverageStatus.COVERED));

        assertThat(oneCoreOfTwoItems.percent()).isEqualTo(66);
        assertThat(oneUsefulOfTwoItems.percent()).isEqualTo(33);
    }

    @Test
    void aPartlyCoveredItemEarnsHalfAndASkippedOneNothing() {
        assertThat(maths.tally(Importance.CORE, CoverageStatus.PARTIAL).percent())
                .isEqualTo(50);
        assertThat(maths.tally(Importance.USEFUL, CoverageStatus.SKIPPED).percent())
                .isZero();
        assertThat(maths.tally(Importance.USEFUL, CoverageStatus.NOT_COVERED).percent())
                .isZero();
    }

    @Test
    void anItemThatIsNotRelevantIsLeftOut() {
        Tally tally = maths.tally(Importance.CORE, CoverageStatus.COVERED)
                .plus(maths.tally(Importance.CORE, CoverageStatus.NOT_RELEVANT));

        assertThat(tally.percent()).isEqualTo(100);
    }

    @Test
    void whenNothingCountsThereIsNoFigure() {
        assertThat(Tally.NONE.percent()).isNull();
        assertThat(maths.tally(Importance.USEFUL, CoverageStatus.NOT_RELEVANT).percent())
                .isNull();
    }

    @Test
    void theFigureRoundsDownSoOnlyACompleteChecklistReachesOneHundred() {
        // 199 of 200 is 99.5%.
        Tally almost = new Tally(199, 200);

        assertThat(almost.percent()).isEqualTo(99);
        assertThat(new Tally(200, 200).percent()).isEqualTo(100);
        // 0.58 * 100 is 57.99999999999999 in floating point.
        assertThat(new Tally(0.58, 1).percent()).isEqualTo(58);
    }

    @Test
    void aUsefulItemWithNoWeightIsOptionalAndLeavesTheFigureAlone() {
        CoverageMaths coreOnly = new CoverageMaths(2, 0, 0.5);

        Tally tally = coreOnly.tally(Importance.CORE, CoverageStatus.COVERED)
                .plus(coreOnly.tally(Importance.USEFUL, CoverageStatus.NOT_COVERED))
                .plus(coreOnly.tally(Importance.USEFUL, CoverageStatus.SKIPPED));

        assertThat(tally.percent()).isEqualTo(100);
        assertThat(coreOnly.tally(Importance.USEFUL, CoverageStatus.COVERED).percent())
                .isNull();
    }

    @Test
    void theWeightsAreConfiguration() {
        CoverageMaths coreOnlyMatters = new CoverageMaths(3, 1, 0.25);

        Tally tally = coreOnlyMatters
                .tally(Importance.CORE, CoverageStatus.PARTIAL)
                .plus(coreOnlyMatters.tally(Importance.USEFUL, CoverageStatus.COVERED));

        // 0.75 + 1 earned of 4.
        assertThat(tally.percent()).isEqualTo(43);
    }
}
