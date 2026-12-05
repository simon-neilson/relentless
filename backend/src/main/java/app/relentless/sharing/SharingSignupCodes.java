package app.relentless.sharing;

import app.relentless.auth.SignupCodes;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A manager's code as an invite (SPEC FR-SHR-02, FR-SHR-10): it lets someone new join within the
 * manager's allowance and records who joined with it. A manager invite makes its account a manager
 * (FR-SHR-01). Sharing itself is asked after setup, in the app, with the same code.
 */
@Component
class SharingSignupCodes implements SignupCodes {

    private final SharingStore store;
    private final SharingProperties properties;

    SharingSignupCodes(SharingStore store, SharingProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean canAdmit(String code) {
        return properties.enabled()
                && store.findCode(code)
                        .filter(found -> found.signups() < found.allowance())
                        .isPresent();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean admit(String code, UUID newUserId) {
        return properties.enabled() && store.signup(code, newUserId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void afterInvite(UUID newUserId, String preferredName) {
        store.managerFromInvite(newUserId, preferredName);
    }
}
