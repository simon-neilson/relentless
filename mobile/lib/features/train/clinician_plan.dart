import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';
import 'package:share_plus/share_plus.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'set_quantities.dart';
import 'train_format.dart';

/// A day as yyyy-mm-dd, shown as "18 Dec 2026".
String planDay(String? day) =>
    day == null ? '' : DateFormat('d MMM y').format(DateTime.parse(day));

/// What the plan sheet gives back: who set it and when, or all null for
/// "not a clinician's plan".
typedef PlanEdit = ({String? setBy, String? setOn, String? reviewOn});

/// A session in the builder that's a clinician's plan, with who set it and
/// its next review; or, for a new session in a category whose plans usually
/// are, the question (FR-TRN-43).
class ClinicianPlanCard extends StatelessWidget {
  const ClinicianPlanCard({
    super.key,
    required this.sessionId,
    required this.setBy,
    required this.setOn,
    required this.reviewOn,
    required this.asks,
    required this.onEdit,
    required this.onNo,
  });

  /// The saved session's id; null until it's saved, when it has no record.
  final String? sessionId;
  final String? setBy;
  final String? setOn;
  final String? reviewOn;
  final bool asks;
  final VoidCallback onEdit;
  final VoidCallback onNo;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    if (setBy == null && !asks) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(bottom: TokenSpace.s12),
      child: GlassCard(
        padding: const EdgeInsets.all(TokenSpace.s12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                const Icon(LucideIcons.stethoscope, size: 18),
                const SizedBox(width: TokenSpace.s8),
                Expanded(
                  child: Text(
                    setBy == null ? l10n.planAsk : l10n.planSetBy(setBy!),
                    style: TokenText.bodyS.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: TokenSpace.s4),
            if (setBy == null)
              Text(l10n.planAskBody, style: muted)
            else ...[
              if (setOn != null || reviewOn != null)
                Text(
                  [
                    if (setOn != null) l10n.planSetOn(planDay(setOn)),
                    if (reviewOn != null) l10n.planReviewOn(planDay(reviewOn)),
                  ].join(' · '),
                  style: muted,
                ),
              Text(l10n.planFollows, style: muted),
            ],
            Wrap(
              spacing: TokenSpace.s4,
              children: [
                if (setBy == null) ...[
                  TextButton(onPressed: onEdit, child: Text(l10n.planAskYes)),
                  TextButton(onPressed: onNo, child: Text(l10n.planAskNo)),
                ] else ...[
                  TextButton(onPressed: onEdit, child: Text(l10n.planChange)),
                  if (sessionId != null)
                    TextButton.icon(
                      icon: const Icon(LucideIcons.fileText, size: 16),
                      label: Text(l10n.planRecord),
                      onPressed: () =>
                          context.push(AppRoutes.trainPlanRecord(sessionId!)),
                    ),
                ],
              ],
            ),
          ],
        ),
      ),
    );
  }
}

/// Who set a plan, when, and when it's next reviewed (FR-TRN-43).
class ClinicianPlanSheet extends StatefulWidget {
  const ClinicianPlanSheet({super.key, this.setBy, this.setOn, this.reviewOn});

  final String? setBy;
  final String? setOn;
  final String? reviewOn;

  @override
  State<ClinicianPlanSheet> createState() => _ClinicianPlanSheetState();
}

class _ClinicianPlanSheetState extends State<ClinicianPlanSheet> {
  late final _who = TextEditingController(text: widget.setBy ?? '');
  late String? _setOn = widget.setOn;
  late String? _reviewOn = widget.reviewOn;

  @override
  void dispose() {
    _who.dispose();
    super.dispose();
  }

  Future<String?> _pick(String? current) async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: current == null ? now : DateTime.parse(current),
      firstDate: DateTime(now.year - 5),
      lastDate: DateTime(now.year + 5),
    );
    return picked == null ? null : DateFormat('yyyy-MM-dd').format(picked);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final who = _who.text.trim();
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(l10n.planClinician, style: TokenText.title),
        const SizedBox(height: TokenSpace.s4),
        Text(
          l10n.planFollows,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s12),
        TextField(
          controller: _who,
          maxLength: 80,
          onChanged: (_) => setState(() {}),
          decoration: InputDecoration(
            labelText: l10n.planWho,
            hintText: l10n.planWhoHint,
          ),
        ),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(LucideIcons.calendar),
          title: Text(l10n.planSetOnLabel),
          subtitle: Text(_setOn == null ? l10n.planPickDate : planDay(_setOn)),
          onTap: () async {
            final day = await _pick(_setOn);
            if (day != null) setState(() => _setOn = day);
          },
        ),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(LucideIcons.calendarCheck),
          title: Text(l10n.planReviewLabel),
          subtitle: Text(
            _reviewOn == null ? l10n.planPickDate : planDay(_reviewOn),
          ),
          onTap: () async {
            final day = await _pick(_reviewOn);
            if (day != null) setState(() => _reviewOn = day);
          },
        ),
        const SizedBox(height: TokenSpace.s12),
        GradientButton(
          label: l10n.planSave,
          onPressed: who.isEmpty
              ? null
              : () => Navigator.of(context).pop<PlanEdit>((
                  setBy: who,
                  setOn: _setOn,
                  reviewOn: _reviewOn,
                )),
        ),
        if (widget.setBy != null)
          TextButton(
            onPressed: () =>
                Navigator.of(context)
                    .pop<PlanEdit>((setBy: null, setOn: null, reviewOn: null)),
            child: Text(l10n.planNotClinician),
          ),
      ],
    );
  }
}

final planRecordProvider = FutureProvider.autoDispose
    .family<PlanRecord, String>(
      (ref, templateId) => ref
          .watch(apiProvider)
          .training
          .getSessionTemplatesByTemplateIdRecord(templateId: templateId),
    );

/// A plan's exercise as planned: "3 sets of 6–10", or "8 × 1:00".
String plannedLine(AppLocalizations l10n, TemplateExerciseItem e) {
  final sets = e.sets ?? 1;
  final each = [
    if (e.targetMeters != null) TrainFormat.distance(e.targetMeters),
    if (e.targetSeconds != null)
      TrainFormat.clock(Duration(seconds: e.targetSeconds!)),
    if (e.targetCount != null) '${e.targetCount}',
  ];
  return each.isEmpty
      ? l10n.planPlannedReps(sets, e.repMin ?? 0, e.repMax ?? 0)
      : l10n.trainRoundsSummary(sets, each.join(' · '), e.restSeconds ?? 0);
}

/// Each exercise of [session] with its done sets: "Name: 20 × 8, 20 × 7".
List<String> doneLines(AppLocalizations l10n, WorkoutView session) => [
  for (final e in session.exercises ?? const <ExerciseView>[])
    if ((e.sets ?? const <SetView>[]).any((s) => s.done == true))
      '${e.name}: ${[for (final s in e.sets!)
        if (s.done == true) figuresOf(l10n, e, s.toJson())].join(', ')}',
];

/// The record as text, to share or print for the appointment.
String planRecordText(AppLocalizations l10n, PlanRecord record) {
  final plan = record.plan;
  final out = StringBuffer()
    ..writeln(record.name ?? '')
    ..writeln(l10n.planSetBy(plan?.setBy ?? ''));
  if (plan?.setOn != null) out.writeln(l10n.planSetOn(planDay(plan!.setOn)));
  if (plan?.reviewOn != null) {
    out.writeln(l10n.planReviewOn(planDay(plan!.reviewOn)));
  }
  out
    ..writeln()
    ..writeln(l10n.planPlanned);
  for (final e in record.planned ?? const <TemplateExerciseItem>[]) {
    out.writeln('- ${e.exerciseName}: ${plannedLine(l10n, e)}');
  }
  final sessions = record.sessions ?? const <WorkoutView>[];
  out
    ..writeln()
    ..writeln(
      record.since == null
          ? l10n.planDoneAll(sessions.length)
          : l10n.planDoneSince(sessions.length, planDay(record.since)),
    );
  for (final s in sessions) {
    out.writeln(planDay(s.occurredOn));
    for (final line in doneLines(l10n, s)) {
      out.writeln('- $line');
    }
  }
  return out.toString().trim();
}

/// A one-page record of what was done of a clinician's plan since it was
/// set or last reviewed, to show or share at the appointment (FR-TRN-43).
class PlanRecordScreen extends ConsumerWidget {
  const PlanRecordScreen({super.key, required this.templateId});

  final String templateId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final record = ref.watch(planRecordProvider(templateId));
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.planRecordTitle),
          actions: [
            if (record case AsyncData(:final value))
              IconButton(
                icon: const Icon(LucideIcons.share),
                tooltip: l10n.trainShare,
                onPressed: () => SharePlus.instance.share(
                  ShareParams(text: planRecordText(l10n, value)),
                ),
              ),
          ],
        ),
        body: switch (record) {
          AsyncData(:final value) => ListView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s8,
              TokenLayout.screenPaddingX,
              TokenSpace.s24,
            ).clearSystemBar(context),
            children: [
              Text(value.name ?? '', style: TokenText.title),
              const SizedBox(height: TokenSpace.s4),
              Text(l10n.planSetBy(value.plan?.setBy ?? ''), style: muted),
              if (value.plan?.setOn != null)
                Text(l10n.planSetOn(planDay(value.plan!.setOn)), style: muted),
              if (value.plan?.reviewOn != null)
                Text(
                  l10n.planReviewOn(planDay(value.plan!.reviewOn)),
                  style: muted,
                ),
              const SizedBox(height: TokenSpace.s16),
              SectionLabel(l10n.planPlanned),
              for (final e in value.planned ?? const <TemplateExerciseItem>[])
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  dense: true,
                  title: Text(e.exerciseName ?? ''),
                  subtitle: Text(plannedLine(l10n, e)),
                ),
              const SizedBox(height: TokenSpace.s12),
              SectionLabel(
                value.since == null
                    ? l10n.planDoneAll(value.sessions?.length ?? 0)
                    : l10n.planDoneSince(
                        value.sessions?.length ?? 0,
                        planDay(value.since),
                      ),
              ),
              if ((value.sessions ?? const []).isEmpty)
                Padding(
                  padding: const EdgeInsets.only(top: TokenSpace.s8),
                  child: Text(l10n.planNothing, style: muted),
                ),
              for (final s in value.sessions ?? const <WorkoutView>[])
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  title: Text(planDay(s.occurredOn)),
                  subtitle: Text(doneLines(l10n, s).join('\n')),
                ),
            ],
          ),
          AsyncError(:final error) => Center(
            child: ErrorMessage(ApiProblem.from(error).message(l10n)),
          ),
          _ => const Center(child: CircularProgressIndicator()),
        },
      ),
    );
  }
}
