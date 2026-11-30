import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../log/log_chat.dart';

/// Words that start a question, so "how's my waist" counts without a "?".
const _questionStarts = {
  'how',
  'hows',
  "how's",
  'what',
  'whats',
  "what's",
  'why',
  'when',
  'where',
  'which',
  'who',
  'whose',
  'should',
  'shall',
  'can',
  'could',
  'would',
  'will',
  'is',
  'isnt',
  "isn't",
  'are',
  'arent',
  "aren't",
  'am',
  'do',
  'does',
  'dont',
  "don't",
  'tell',
  'explain',
  'compare',
  'show',
  'give',
  'help',
  'suggest',
  'any',
};

/// Whether [text] reads as a question rather than something to record
/// (FR-NLI-10). A "?" anywhere, or a question word first, counts.
bool looksLikeQuestion(String text) {
  final trimmed = text.trim().toLowerCase().replaceAll('\u2019', "'");
  if (trimmed.contains('?')) return true;
  final first = trimmed.split(RegExp(r'[\s,.!]+')).firstOrNull ?? '';
  return _questionStarts.contains(first);
}

/// Coach answers and Log records (FR-NLI-10). Before Coach answers
/// something that reads like a log ("2 eggs and toast"), this asks which
/// was meant. Logging sends it to today's Log chat and opens Log.
///
/// Returns true when the coach should answer it.
Future<bool> askOrLog(BuildContext context, WidgetRef ref, String text) async {
  if (looksLikeQuestion(text)) return true;
  final choice = await showAppSheet<bool>(
    context: context,
    builder: (context) {
      final l10n = AppLocalizations.of(context);
      return SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s16,
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
          ),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(l10n.askOrLogTitle, style: TokenText.displayM),
              const SizedBox(height: TokenSpace.s8),
              Text(
                l10n.askOrLogBody,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
              const SizedBox(height: TokenSpace.s16),
              FilledButton(
                key: const ValueKey('askOrLogLog'),
                onPressed: () => Navigator.of(context).pop(false),
                child: Text(l10n.askOrLogLog),
              ),
              const SizedBox(height: TokenSpace.s8),
              TextButton(
                key: const ValueKey('askOrLogAsk'),
                onPressed: () => Navigator.of(context).pop(true),
                child: Text(l10n.askOrLogAsk),
              ),
            ],
          ),
        ),
      );
    },
  );
  if (choice == null) return false;
  if (choice) return true;
  if (!context.mounted) return false;
  unawaited(ref.read(logChatProvider.notifier).send(text));
  context.go(AppRoutes.log);
  return false;
}
