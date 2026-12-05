package app.relentless.ai;

import com.anthropic.errors.AnthropicException;

/**
 * A person's own AI failed or can't do what was asked (SPEC FR-OWN-05). It's an {@link
 * AnthropicException}, so every caller that handles Claude being unreachable handles this too. Its
 * message is written for the person, names their provider and says what to do; show it as it is.
 */
public class PersonalAiException extends AnthropicException {

    public PersonalAiException(String message) {
        super(message);
    }

    public PersonalAiException(String message, Throwable cause) {
        super(message, cause);
    }
}
