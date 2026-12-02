import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/consent/legal_document.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  final l10n = AppLocalizationsEn();

  test('the privacy notice names who runs Relentless and where to write', () {
    const text = 'Run by {{operator}}. Contact {{contact}}.';
    const contact = LegalContactResponse(
      operatorName: 'Example Operator',
      privacyEmail: 'privacy@example.com',
    );

    expect(
      fillLegalContact(text, contact, l10n),
      'Run by Example Operator. Contact privacy@example.com.',
    );
  });

  test('with nothing set, or offline, it points to whoever invited them', () {
    const text = 'Run by {{operator}}. Contact {{contact}}.';

    expect(
      fillLegalContact(text, null, l10n),
      'Run by the person who invited you. Contact them directly.',
    );
    expect(
      fillLegalContact(text, const LegalContactResponse(), l10n),
      'Run by the person who invited you. Contact them directly.',
    );
  });

  test('the bundled privacy notice has both placeholders', () async {
    final notice = await rootBundle.loadString('assets/legal/privacy.md');

    expect(notice, contains('{{operator}}'));
    expect(notice, contains('{{contact}}'));
  });
}
