/// Route paths, in one place so screens never hard-code them.
abstract final class AppRoutes {
  static const splash = '/';

  // Signed out.
  static const welcome = '/welcome';
  static const signIn = '/sign-in';
  static const register = '/register';

  // Signed in, before onboarding is done.
  static const consent = '/consent';

  // The tabs.
  static const today = '/today';
  static const log = '/log';
  static const train = '/train';
  static const trends = '/trends';
  static const coach = '/coach';

  static const profile = '/profile';
  static const settings = '/settings';

  /// The M2 Health Connect probe (SPEC §4.14).
  static const healthConnectProbe = '/health-connect-probe';

  /// The tour again, from Settings (FR-ACC-09).
  static const tour = '/tour';

  /// The only routes someone who isn't signed in can see.
  static const signedOut = {welcome, signIn, register};
}
