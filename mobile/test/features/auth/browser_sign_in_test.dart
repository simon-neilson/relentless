import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/auth/browser_sign_in.dart';
import 'package:relentless/features/auth/provider_button.dart';

void main() {
  group('sign-in through the browser (D58)', () {
    test('the challenge is the verifier\'s SHA-256, as PKCE\'s S256', () {
      // base64url(SHA-256(verifier)) without padding, as the server works it
      // out (BrowserSignInService.challenge).
      expect(
        PluginBrowserSignIn.challengeOf(
          'dBjftJeZ4CVP-mJ92K9Bvb7wQ9JvC0e57IzD9WwWCcM',
        ),
        'tTAakpC4r9Fl0Jkup8pQ3tytMI3aOs8s9XB11QiDajU',
      );
      expect(PluginBrowserSignIn.newVerifier(), hasLength(43));
    });

    test('reads the ticket, or the error, the browser came back with', () {
      expect(
        PluginBrowserSignIn.ticketFrom(
          'relentless-auth://signed-in?ticket=abc',
        ),
        'abc',
      );
      for (final (error, failure) in [
        ('cancelled', BrowserSignInFailure.canceled),
        ('unavailable', BrowserSignInFailure.notConfigured),
        ('too-many', BrowserSignInFailure.tooMany),
        ('failed', BrowserSignInFailure.failed),
      ]) {
        expect(
          () => PluginBrowserSignIn.ticketFrom(
            'relentless-auth://signed-in?error=$error',
          ),
          throwsA(failure),
        );
      }
    });

    test('Apple\'s mark draws from its path', () {
      final path = parseMarkPath('M1 2c1 1 2 2 3 3zM5 5c1 0 1 1 0 1z');
      expect(path.getBounds().left, 1);
      expect(path.getBounds().bottom, 6);
    });
  });
}
