import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import 'demo_account.dart';
import 'session.dart';

/// Try a demo (FR-ACC-12): the made-up people anyone can open, one shared
/// account each, with no password. On success the router moves on by itself.
Future<void> showDemoSheet(
  BuildContext context, {
  required Future<String> Function() timezone,
}) => showAppSheet<void>(
  context: context,
  isScrollControlled: true,
  showDragHandle: true,
  builder: (_) => _DemoSheet(timezone: timezone),
);

class _DemoSheet extends ConsumerStatefulWidget {
  const _DemoSheet({required this.timezone});

  final Future<String> Function() timezone;

  @override
  ConsumerState<_DemoSheet> createState() => _DemoSheetState();
}

/// How long opening a demo takes before the sheet says why it's waiting.
const demoSlowAfter = Duration(seconds: 3);

class _DemoSheetState extends ConsumerState<_DemoSheet> {
  String? _opening;
  String? _openingName;
  String? _error;
  bool _slow = false;
  Timer? _slowTimer;

  @override
  void dispose() {
    _slowTimer?.cancel();
    super.dispose();
  }

  Future<void> _open(DemoProfileOption profile) async {
    final id = profile.id;
    if (id == null) return;
    final l10n = AppLocalizations.of(context);
    final navigator = Navigator.of(context);
    setState(() {
      _opening = id;
      _openingName = (profile.name ?? '').split(',').first;
      _error = null;
    });
    // A demo nobody has opened since an update is built on the spot, which can
    // take a minute or two: say so rather than spin.
    _slowTimer = Timer(demoSlowAfter, () {
      if (mounted) setState(() => _slow = true);
    });
    try {
      final timezone = await widget.timezone();
      await ref
          .read(sessionProvider.notifier)
          .signInToDemo(profileId: id, timezone: timezone);
      if (navigator.mounted) navigator.pop();
    } on ApiProblem catch (problem) {
      if (mounted) setState(() => _error = problem.message(l10n));
    } finally {
      _slowTimer?.cancel();
      if (mounted) {
        setState(() {
          _opening = null;
          _slow = false;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final profiles = ref.watch(demoProfilesProvider);
    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(
        TokenSpace.s20,
        0,
        TokenSpace.s20,
        TokenSpace.s24,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(l10n.demoTitle, style: TokenText.title),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.demoIntro,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s16),
          ...switch (profiles) {
            AsyncData(:final value) when value.isEmpty => [Text(l10n.demoNone)],
            AsyncData(:final value) => [
              for (final profile in value)
                Padding(
                  padding: const EdgeInsets.only(bottom: TokenSpace.s8),
                  child: ListTile(
                    contentPadding: const EdgeInsets.symmetric(
                      horizontal: TokenSpace.s14,
                      vertical: TokenSpace.s4,
                    ),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(TokenRadius.tile),
                      side: const BorderSide(color: TokenColors.borderGlass),
                    ),
                    tileColor: TokenColors.surfaceGlass,
                    leading: const Icon(
                      Icons.person_outline,
                      color: TokenColors.accentLight,
                    ),
                    title: Text(profile.name ?? ''),
                    subtitle: Text(profile.summary ?? ''),
                    trailing: _opening == profile.id
                        ? const SizedBox.square(
                            dimension: 20,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : const Icon(Icons.chevron_right),
                    enabled: _opening == null,
                    onTap: () => _open(profile),
                  ),
                ),
            ],
            AsyncError() => [ErrorMessage(l10n.demoUnavailable)],
            _ => [
              const Center(
                child: Padding(
                  padding: EdgeInsets.all(TokenSpace.s16),
                  child: CircularProgressIndicator(),
                ),
              ),
            ],
          },
          if (_slow && _opening != null) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              l10n.demoOpeningSlow(_openingName ?? ''),
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
          if (_error case final error?) ...[
            const SizedBox(height: TokenSpace.s8),
            ErrorMessage(error),
          ],
        ],
      ),
    );
  }
}
