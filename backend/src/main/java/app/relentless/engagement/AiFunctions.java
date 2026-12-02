package app.relentless.engagement;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Which function an AI call served, for the usage ledger (FR-ADM-09). */
@Component
public class AiFunctions {

    private final FunctionRegistry registry;

    AiFunctions(FunctionRegistry registry) {
        this.registry = registry;
    }

    /**
     * The function of the request being handled, else the one the agent serves, else null for an
     * agent the registry doesn't know.
     */
    public @Nullable String of(String task) {
        return CurrentFunction.get()
                .or(() -> registry.forAgent(task).map(FunctionRegistry.AppFunction::id))
                .orElse(null);
    }
}
