import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/form_page.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/section_label.dart';
import '../auth/session.dart';
import 'consents_complete.dart';

/// The user's consents as the server has them.
final consentsProvider = FutureProvider.autoDispose<ConsentsResponse>(
  (ref) => ref.watch(apiProvider).consents.getMeConsents(),
);

/// First-run consent (FR-ACC-03, SPEC §9.4): the terms, the privacy notice,
/// storing health information, and AI processing by Anthropic outside
/// Australia. Each is a separate, explicit opt-in, unticked to start with.
/// The app goes on only once all four are current.
class ConsentScreen extends ConsumerStatefulWidget {
  const ConsentScreen({super.key});

  @override
  ConsumerState<ConsentScreen> createState() => _ConsentScreenState();
}

class _ConsentScreenState extends ConsumerState<ConsentScreen> {
  final _ticked = <ConsentStatusKind>{};
  bool _busy = false;
  ApiProblem? _problem;

  Future<void> _submit(List<ConsentStatus> consents) async {
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      final response = await ref
          .read(apiProvider)
          .consents
          .postMeConsents(
            body: RecordConsentsRequest(
              decisions: [
                for (final consent in consents)
                  if (consent.current != true)
                    ConsentDecision(
                      kind: ConsentDecisionKind.fromJson(
                        consent.kind!.toJson(),
                      ),
                      action: ConsentDecisionAction.grant,
                      version: consent.currentVersion,
                    ),
              ],
            ),
          );
      // The router moves on when this becomes true.
      await ref
          .read(consentsCompleteProvider.notifier)
          .set(complete: response.complete ?? false);
    } on Object catch (error) {
      if (mounted) setState(() => _problem = ApiProblem.from(error));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final consents = ref.watch(consentsProvider);

    return FormPage(
      title: l10n.consentTitle,
      intro: l10n.consentIntro,
      children: [
        ...switch (consents) {
          AsyncData(value: final response) => _form(
            l10n,
            response.consents ?? const [],
          ),
          AsyncError(:final error) => [
            ErrorMessage(ApiProblem.from(error).message(l10n)),
            const SizedBox(height: TokenSpace.s16),
            TextButton(
              onPressed: () => ref.invalidate(consentsProvider),
              child: Text(l10n.tryAgain),
            ),
          ],
          _ => [const Center(child: CircularProgressIndicator())],
        },
        TextButton(
          onPressed: () => ref.read(sessionProvider.notifier).signOut(),
          child: Text(l10n.signOut),
        ),
      ],
    );
  }

  List<Widget> _form(AppLocalizations l10n, List<ConsentStatus> consents) {
    bool agreed(ConsentStatus consent) =>
        consent.current == true || _ticked.contains(consent.kind);
    final allAgreed = consents.isNotEmpty && consents.every(agreed);

    return [
      for (final consent in consents) ...[
        GlassCard(
          padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
          child: CheckboxListTile(
            value: agreed(consent),
            onChanged: consent.current == true
                ? null
                : (value) => setState(() {
                    value == true
                        ? _ticked.add(consent.kind!)
                        : _ticked.remove(consent.kind);
                  }),
            controlAffinity: ListTileControlAffinity.leading,
            title: Text(_title(l10n, consent.kind!), style: TokenText.title),
            subtitle: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const SizedBox(height: TokenSpace.s4),
                Text(
                  _body(l10n, consent.kind!),
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
                if (consent.kind
                    case ConsentStatusKind.terms ||
                        ConsentStatusKind.privacy) ...[
                  const SizedBox(height: TokenSpace.s8),
                  SectionLabel(
                    l10n.consentVersion(consent.currentVersion ?? 1),
                  ),
                ],
              ],
            ),
          ),
        ),
        const SizedBox(height: TokenLayout.cardGap),
      ],
      if (_problem case final problem?) ...[
        ErrorMessage(problem.message(l10n)),
        const SizedBox(height: TokenSpace.s16),
      ],
      const SizedBox(height: TokenSpace.s8),
      GradientButton(
        label: l10n.consentAgree,
        busy: _busy,
        onPressed: allAgreed ? () => _submit(consents) : null,
      ),
      const SizedBox(height: TokenSpace.s8),
    ];
  }

  String _title(AppLocalizations l10n, ConsentStatusKind kind) =>
      switch (kind) {
        ConsentStatusKind.terms => l10n.consentTermsTitle,
        ConsentStatusKind.privacy => l10n.consentPrivacyTitle,
        ConsentStatusKind.healthData => l10n.consentHealthTitle,
        ConsentStatusKind.aiProcessing => l10n.consentAiTitle,
      };

  String _body(AppLocalizations l10n, ConsentStatusKind kind) => switch (kind) {
    ConsentStatusKind.terms => l10n.consentTermsBody,
    ConsentStatusKind.privacy => l10n.consentPrivacyBody,
    ConsentStatusKind.healthData => l10n.consentHealthBody,
    ConsentStatusKind.aiProcessing => l10n.consentAiBody,
  };
}
