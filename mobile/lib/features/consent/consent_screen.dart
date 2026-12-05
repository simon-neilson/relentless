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
import 'consent_copy.dart';
import '../sharing/manager_only.dart';
import '../sharing/people_data.dart';
import 'consents_complete.dart';
import 'legal_document.dart';

/// The user's consents as the server has them.
///
/// Riverpod would retry a failure by itself for about 40 seconds, showing a
/// spinner all the while. The screens have a Try again button instead.
final consentsProvider = FutureProvider.autoDispose<ConsentsResponse>(
  (ref) => ref.watch(apiProvider).consents.getMeConsents(),
  retry: (_, _) => null,
);

/// First-run consent (FR-ACC-03, SPEC §9.4): the terms, the privacy notice,
/// storing health information, and AI processing by Anthropic outside
/// Australia. Each is a separate, explicit opt-in, unticked to start with.
/// The app goes on only once all four are current.
///
/// It comes back when a consent lapses: a document has a new version, or the
/// user withdrew health-data consent in Data & privacy. Someone who withdrew
/// AI processing there may leave it unticked (FR-DATA-04).
///
/// A manager can pick "I'm here for the people I look after" (FR-SHR-01):
/// then only the terms and the privacy notice are asked for, and the app
/// opens on People.
class ConsentScreen extends ConsumerStatefulWidget {
  const ConsentScreen({super.key});

  @override
  ConsumerState<ConsentScreen> createState() => _ConsentScreenState();
}

class _ConsentScreenState extends ConsumerState<ConsentScreen> {
  final _ticked = <ConsentStatusKind>{};

  /// The manager's choice, once they make one; until then, as it stands.
  bool? _managerOnly;
  bool _busy = false;
  ApiProblem? _problem;

  bool get _onlyForPeople => _managerOnly ?? ref.read(managerOnlyProvider);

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
                  if (_ticked.contains(consent.kind))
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
      // The router moves on when this becomes true. A changed choice asks
      // the server again, by its own rules.
      if (_managerOnly case final only?
          when only != ref.read(managerOnlyProvider)) {
        await ref.read(managerOnlyProvider.notifier).set(only);
      } else {
        await ref.read(consentsCompleteProvider.notifier).update(response);
      }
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

  List<Widget> _form(AppLocalizations l10n, List<ConsentStatus> all) {
    final manager = ref.watch(managerProvider).value != null;
    final consents = ConsentRules.asked(
      all,
      managerOnly: manager && _onlyForPeople,
    );
    bool agreed(ConsentStatus consent) =>
        consent.current == true || _ticked.contains(consent.kind);
    final allAgreed =
        consents.isNotEmpty &&
        consents.every(
          (consent) => agreed(consent) || ConsentRules.isAiOptOut(consent),
        );

    return [
      if (manager) ...[
        GlassCard(
          padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
          child: SwitchListTile(
            value: _onlyForPeople,
            onChanged: _busy
                ? null
                : (value) => setState(() => _managerOnly = value),
            title: Text(l10n.managerOnlyChoice, style: TokenText.title),
            subtitle: Padding(
              padding: const EdgeInsets.only(top: TokenSpace.s4),
              child: Text(
                l10n.managerOnlyAbout,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ),
          ),
        ),
        const SizedBox(height: TokenLayout.cardGap),
      ],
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
            title: Text(consent.kind!.title(l10n), style: TokenText.title),
            subtitle: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const SizedBox(height: TokenSpace.s4),
                Text(
                  consent.kind!.body(l10n),
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
                if (hasLegalDocument(consent.kind)) ...[
                  const SizedBox(height: TokenSpace.s8),
                  Row(
                    children: [
                      SectionLabel(
                        l10n.consentVersion(consent.currentVersion ?? 1),
                      ),
                      const Spacer(),
                      // Read before agreeing (app review, recommendation 5).
                      TextButton(
                        onPressed: () =>
                            showLegalDocument(context, consent.kind!),
                        child: Text(l10n.legalRead),
                      ),
                    ],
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
}
