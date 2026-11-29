package app.relentless.ai;

/**
 * A tool that always waits for the person, such as {@code ask_user}. The loop runs it after the
 * other tools in the same message, so their results are in before it pauses.
 */
public interface PausingTool extends AiTool {}
