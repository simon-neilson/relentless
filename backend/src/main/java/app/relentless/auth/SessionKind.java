package app.relentless.auth;

/**
 * What a sign-in session is for (FR-ACC-02, FR-WEB-03). The phone app keeps its refresh token in
 * secure storage and its session lasts a year. The web client keeps its refresh token in an
 * {@code HttpOnly} cookie and its session is shorter; on a shared computer the cookie ends when the
 * browser closes.
 *
 * @param client {@code app} or {@code web}
 * @param browserSession for the web, whether the cookie lasts only until the browser closes
 */
record SessionKind(String client, boolean browserSession) {

    static final SessionKind APP = new SessionKind("app", false);

    static SessionKind web(boolean browserSession) {
        return new SessionKind("web", browserSession);
    }

    boolean isWeb() {
        return "web".equals(client);
    }
}
