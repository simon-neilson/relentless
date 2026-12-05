import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/markdown_text.dart';
import '../../ui/slow_load_note.dart';

/// The full terms and privacy notice, bundled with the app so they can be
/// read before agreeing, with no connection (FR-ACC-03; app review,
/// recommendation 5). The text is in assets/legal/.
final legalDocumentProvider = FutureProvider.family<String, ConsentStatusKind>(
  (ref, kind) => rootBundle.loadString(switch (kind) {
    ConsentStatusKind.terms => 'assets/legal/terms.md',
    _ => 'assets/legal/privacy.md',
  }),
);

/// Who runs this server and where privacy questions go, filled into the
/// privacy notice (SPEC §9.1). Null when it can't be loaded, such as offline:
/// the notice then points to whoever invited the reader.
final legalContactProvider = FutureProvider<LegalContactResponse?>((ref) async {
  try {
    return await ref.watch(apiProvider).consents.getLegalContact();
  } on Object {
    return null;
  }
});

/// Fills the operator and contact placeholders in a legal document.
String fillLegalContact(
  String text,
  LegalContactResponse? contact,
  AppLocalizations l10n,
) => text
    .replaceAll(
      '{{operator}}',
      contact?.operatorName ?? l10n.legalOperatorFallback,
    )
    .replaceAll(
      '{{contact}}',
      contact?.privacyEmail ?? l10n.legalContactFallback,
    );

/// Whether [kind] has a document to read.
bool hasLegalDocument(ConsentStatusKind? kind) =>
    kind == ConsentStatusKind.terms || kind == ConsentStatusKind.privacy;

/// Opens the document for [kind] in a sheet over the screen.
Future<void> showLegalDocument(BuildContext context, ConsentStatusKind kind) =>
    showAppSheet<void>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => _LegalSheet(kind),
    );

class _LegalSheet extends ConsumerWidget {
  const _LegalSheet(this.kind);

  final ConsentStatusKind kind;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final text = ref.watch(legalDocumentProvider(kind));
    final contact = kind == ConsentStatusKind.privacy
        ? ref.watch(legalContactProvider).value
        : null;
    return DraggableScrollableSheet(
      expand: false,
      initialChildSize: 0.9,
      minChildSize: 0.5,
      builder: (context, controller) => ListView(
        controller: controller,
        padding: const EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenSpace.s16,
          TokenLayout.screenPaddingX,
          TokenSpace.s24,
        ),
        children: [
          switch (text) {
            AsyncData(:final value) => MarkdownText(
              fillLegalContact(value, contact, l10n),
            ),
            AsyncError() => Text(l10n.legalNotLoaded),
            _ => const LoadingCentre(),
          },
          const SizedBox(height: TokenSpace.s16),
          TextButton(
            onPressed: () => Navigator.of(context).pop(),
            child: Text(l10n.legalClose),
          ),
        ],
      ),
    );
  }
}
