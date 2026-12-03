import 'package:relentless/features/auth/browser_sign_in.dart';

/// Stands in for the browser tab (D58): hands back a ticket, or throws
/// [failure], and remembers which providers were asked.
class FakeBrowserSignIn implements BrowserSignIn {
  static const goodTicket = 'browser-ticket';
  static const verifier = 'verifier-verifier-verifier-verifier-verifie';

  BrowserSignInFailure? failure;
  final List<BrowserProvider> asked = [];

  @override
  Future<BrowserTicket> ticket(BrowserProvider provider) async {
    asked.add(provider);
    if (failure case final failure?) throw failure;
    return (ticket: goodTicket, verifier: verifier);
  }
}
