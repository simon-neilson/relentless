package app.relentless.ai;

import com.anthropic.models.messages.StopReason;
import org.jspecify.annotations.Nullable;

/**
 * How a turn moves on when something goes wrong (FR-AI-03): which model it's on, and whether a
 * failed call is asked again, handed to the task's escalation model, or ends the turn. It holds no
 * connection to Claude, so the rules can be tested on their own.
 *
 * <p>The rules: a call that fails on a passing fault (a stream cut off or overloaded part-way) is
 * asked once more. After that, or for any other failure, the escalation model gets one go before
 * the turn gives up. A refusal or a cut-off answer isn't kept, and goes to the escalation model
 * once. Two tool calls the API turned away as invalid, or a tool that asks for it, move the rest of
 * the turn to the escalation model too.
 */
final class TurnPolicy {

    /** What the loop does next. */
    enum Next {
        /** Ask the same model again. */
        RETRY,
        /** Ask again, on the escalation model. */
        ESCALATE,
        /** End the turn and say it didn't work. */
        FAIL,
        /** End the turn and say it can't help with that one. */
        DECLINE
    }

    private final @Nullable String escalation;
    private String model;
    private boolean escalated;
    private boolean retried;
    private int invalidCalls;

    TurnPolicy(String model, boolean escalated, @Nullable String escalation) {
        this.model = model;
        this.escalated = escalated;
        this.escalation = escalation;
    }

    String model() {
        return model;
    }

    boolean escalated() {
        return escalated;
    }

    /** After a call that failed before any answer could be kept. */
    Next afterFailedCall(boolean passing) {
        if (!retried && passing) {
            retried = true;
            return Next.RETRY;
        }
        if (canEscalate() && !escalation.equals(model)) {
            escalate();
            return Next.ESCALATE;
        }
        return Next.FAIL;
    }

    /** Whether an answer that stopped this way can't be kept: refused, cut off, or too long for the model. */
    static boolean unkept(StopReason stop) {
        return stop.equals(StopReason.REFUSAL)
                || stop.equals(StopReason.MAX_TOKENS)
                || stop.equals(StopReason.MODEL_CONTEXT_WINDOW_EXCEEDED);
    }

    /** After an answer that {@linkplain #unkept can't be kept}. */
    Next afterUnkeptAnswer(StopReason stop) {
        if (canEscalate()) {
            escalate();
            return Next.ESCALATE;
        }
        return stop.equals(StopReason.REFUSAL) ? Next.DECLINE : Next.FAIL;
    }

    /**
     * After a round of tool calls: whether the rest of the turn moves to the escalation model.
     *
     * @param asked a tool asked for the escalation model
     * @param invalid how many of the round's calls were turned away as invalid
     */
    boolean afterTools(boolean asked, int invalid) {
        invalidCalls += invalid;
        if ((asked || invalidCalls >= 2) && canEscalate()) {
            escalate();
            return true;
        }
        return false;
    }

    private boolean canEscalate() {
        return !escalated && escalation != null;
    }

    private void escalate() {
        model = escalation;
        escalated = true;
    }
}
