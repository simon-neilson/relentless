import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/markdown_text.dart';

/// The full terms and privacy notice, bundled with the app so they can be
/// read before agreeing, with no connection (FR-ACC-03; app review,
/// recommendation 5). The text is in assets/legal/.
final legalDocumentProvider = FutureProvider.family<String, ConsentStatusKind>(
  (ref, kind) => rootBundle.loadString(switch (kind) {
    ConsentStatusKind.terms => 'assets/legal/terms.md',
    _ => 'assets/legal/privacy.md',
  }),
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
            AsyncData(:final value) => MarkdownText(value),
            AsyncError() => Text(l10n.legalNotLoaded),
            _ => const Center(child: CircularProgressIndicator()),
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
