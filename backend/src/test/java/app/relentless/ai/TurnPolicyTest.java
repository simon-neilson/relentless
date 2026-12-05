package app.relentless.ai;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.TurnPolicy.Next;
import com.anthropic.models.messages.StopReason;
import org.junit.jupiter.api.Test;

/** How a turn moves on when a call fails or an answer can't be kept (FR-AI-03). */
class TurnPolicyTest {

    @Test
    void aPassingFaultIsAskedAgainOnceThenGoesToTheEscalationModel() {
        TurnPolicy policy = new TurnPolicy("small", false, "large");

        assertThat(policy.afterFailedCall(true)).isEqualTo(Next.RETRY);
        assertThat(policy.model()).isEqualTo("small");
        assertThat(policy.afterFailedCall(true)).isEqualTo(Next.ESCALATE);
        assertThat(policy.model()).isEqualTo("large");
        assertThat(policy.escalated()).isTrue();
        assertThat(policy.afterFailedCall(true)).isEqualTo(Next.FAIL);
    }

    @Test
    void anyOtherFailureGoesStraightToTheEscalationModel() {
        TurnPolicy policy = new TurnPolicy("small", false, "large");

        assertThat(policy.afterFailedCall(false)).isEqualTo(Next.ESCALATE);
        assertThat(policy.afterFailedCall(false)).isEqualTo(Next.FAIL);
    }

    @Test
    void aFailedCallOnTheEscalationModelItselfEndsTheTurn() {
        assertThat(new TurnPolicy("large", false, "large").afterFailedCall(false))
                .isEqualTo(Next.FAIL);
        assertThat(new TurnPolicy("small", false, null).afterFailedCall(false)).isEqualTo(Next.FAIL);
        assertThat(new TurnPolicy("small", true, "large").afterFailedCall(false))
                .isEqualTo(Next.FAIL);
    }

    @Test
    void refusedAndCutOffAnswersAreNotKept() {
        assertThat(TurnPolicy.unkept(StopReason.REFUSAL)).isTrue();
        assertThat(TurnPolicy.unkept(StopReason.MAX_TOKENS)).isTrue();
        assertThat(TurnPolicy.unkept(StopReason.MODEL_CONTEXT_WINDOW_EXCEEDED)).isTrue();
        assertThat(TurnPolicy.unkept(StopReason.END_TURN)).isFalse();
        assertThat(TurnPolicy.unkept(StopReason.TOOL_USE)).isFalse();
        assertThat(TurnPolicy.unkept(StopReason.PAUSE_TURN)).isFalse();
    }

    @Test
    void anAnswerThatCantBeKeptGoesToTheEscalationModelOnce() {
        TurnPolicy policy = new TurnPolicy("small", false, "large");

        assertThat(policy.afterUnkeptAnswer(StopReason.REFUSAL)).isEqualTo(Next.ESCALATE);
        assertThat(policy.model()).isEqualTo("large");
        assertThat(policy.afterUnkeptAnswer(StopReason.REFUSAL)).isEqualTo(Next.DECLINE);
        assertThat(policy.afterUnkeptAnswer(StopReason.MAX_TOKENS)).isEqualTo(Next.FAIL);
    }

    @Test
    void withNoEscalationModelARefusalIsDeclinedAndACutOffFails() {
        TurnPolicy policy = new TurnPolicy("small", false, null);

        assertThat(policy.afterUnkeptAnswer(StopReason.REFUSAL)).isEqualTo(Next.DECLINE);
        assertThat(policy.afterUnkeptAnswer(StopReason.MODEL_CONTEXT_WINDOW_EXCEEDED))
                .isEqualTo(Next.FAIL);
        assertThat(policy.model()).isEqualTo("small");
    }

    @Test
    void twoInvalidToolCallsOverTheTurnMoveItToTheEscalationModel() {
        TurnPolicy policy = new TurnPolicy("small", false, "large");

        assertThat(policy.afterTools(false, 1)).isFalse();
        assertThat(policy.afterTools(false, 0)).isFalse();
        assertThat(policy.afterTools(false, 1)).isTrue();
        assertThat(policy.model()).isEqualTo("large");
        assertThat(policy.afterTools(true, 2)).isFalse();
    }

    @Test
    void aToolCanAskForTheEscalationModel() {
        TurnPolicy policy = new TurnPolicy("small", false, "large");

        assertThat(policy.afterTools(true, 0)).isTrue();
        assertThat(policy.escalated()).isTrue();
        assertThat(new TurnPolicy("small", false, null).afterTools(true, 5)).isFalse();
    }
}
