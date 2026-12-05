import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';
import 'package:qr_flutter/qr_flutter.dart';
import 'package:share_plus/share_plus.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../../ui/segmented.dart';
import '../../ui/bottom_insets.dart';
import '../shell/tab_page.dart';
import 'people_data.dart';

/// People, the manager's section (FR-SHR-06): everyone sharing with them,
/// with the last session in kind words, and the code to give people
/// (FR-SHR-02). Read-only: nothing here changes anyone's record.

class PeopleScreen extends ConsumerStatefulWidget {
  const PeopleScreen({super.key});

  @override
  ConsumerState<PeopleScreen> createState() => _PeopleScreenState();
}

class _PeopleScreenState extends ConsumerState<PeopleScreen> {
  PeopleSort _sort = PeopleSort.recent;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final manager = ref.watch(managerProvider).value;
    final people = ref.watch(peopleProvider);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);

    return RefreshIndicator(
      onRefresh: () => ref.refresh(peopleProvider.future),
      child: TabPage(
        title: l10n.peopleTitle,
        children: [
          if (manager == null)
            Text(l10n.peopleNotManager, style: muted)
          else ...[
            Segmented<PeopleSort>(
              semanticLabel: l10n.peopleSortBy,
              segments: [
                (PeopleSort.recent, l10n.peopleSortRecent),
                (PeopleSort.longest, l10n.peopleSortLongest),
                (PeopleSort.name, l10n.peopleSortName),
              ],
              selected: _sort,
              onSelected: (sort) => setState(() => _sort = sort),
            ),
            ...switch (people) {
              AsyncValue(value: final response?) => [
                if ((response.people ?? const []).isEmpty)
                  Text(l10n.peopleNoOne, style: muted)
                else
                  GlassCard(
                    padding: EdgeInsets.zero,
                    child: Column(
                      children: [
                        for (final (i, person) in sortPeople(
                          response.people!,
                          _sort,
                        ).indexed) ...[
                          if (i > 0) const Divider(height: 1),
                          _PersonTile(person: person),
                        ],
                      ],
                    ),
                  ),
                Text(l10n.peopleJoined(response.joined ?? 0), style: muted),
                SectionLabel(l10n.peopleAddSomeone),
                if (manager.termsAccepted == true)
                  _CodeCard(code: response.code)
                else
                  _TermsCard(profile: manager),
              ],
              AsyncError(:final error) => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(
                  onPressed: () => ref.invalidate(peopleProvider),
                  child: Text(l10n.tryAgain),
                ),
              ],
              _ => [const Center(child: CircularProgressIndicator())],
            },
            SectionLabel(l10n.peopleHowTheySeeYou),
            _ProfileCard(profile: manager),
          ],
        ],
      ),
    );
  }
}

class _PersonTile extends ConsumerWidget {
  const _PersonTile({required this.person});

  final PersonSummary person;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final now = ref.watch(clockProvider)();
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    if (person.endedAt != null) {
      return ListTile(
        leading: const SizedBox(width: 8),
        title: Text(person.name ?? '', style: muted),
        subtitle: Text(l10n.peopleEnded, style: muted),
      );
    }
    final last = person.lastSession;
    final lastWords = person.privateAccount == true
        ? l10n.peoplePrivate
        : [
            lastSessionWords(l10n, last?.day, now),
            if (last?.name case final name? when last?.day != null) name,
          ].join(' · ');
    final week = weekWords(
      l10n,
      person.sessionsThisWeek ?? 0,
      person.weeklyTarget,
    );
    final records = person.recordsThisWeek ?? 0;
    return ListTile(
      leading: SizedBox(
        width: 8,
        child: person.newSinceLook == true
            ? Semantics(
                label: l10n.peopleNew,
                child: Container(
                  width: 8,
                  height: 8,
                  decoration: const BoxDecoration(
                    color: TokenColors.accentLight,
                    shape: BoxShape.circle,
                  ),
                ),
              )
            : null,
      ),
      title: Text(personTitle(person)),
      subtitle: Text(
        [
          lastWords,
          week,
          if (records > 0) l10n.peopleRecords(records),
        ].join('\n'),
        style: muted,
      ),
      isThreeLine: true,
      trailing: const Icon(LucideIcons.chevronRight),
      onTap: () => context.push(AppRoutes.person(person.shareId!)),
      onLongPress: () => _remove(context, ref),
    );
  }

  Future<void> _remove(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final name = person.name ?? '';
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.peopleRemoveTitle(name)),
        content: Text(l10n.peopleRemoveBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(l10n.peopleKeep),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(l10n.peopleRemove),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    try {
      await ref
          .read(apiProvider)
          .people
          .deletePeopleByShareId(shareId: person.shareId!);
      ref.invalidate(peopleProvider);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }
}

/// The person's name, with the manager's own label after it when there's one.
String personTitle(PersonSummary? person) => [
  person?.name ?? '',
  if (person?.label case final label? when label.isNotEmpty) label,
].join(' · ');

/// Asks for the manager's own label for [person] (FR-SHR-06), and saves it.
/// Only the manager sees it; an empty one clears it.
Future<void> editPersonLabel(
  BuildContext context,
  WidgetRef ref,
  PersonSummary person,
) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final label = await showDialog<String>(
    context: context,
    builder: (_) => _LabelDialog(label: person.label ?? ''),
  );
  if (label == null) return;
  try {
    await ref
        .read(apiProvider)
        .people
        .patchPeopleByShareId(
          shareId: person.shareId!,
          body: PersonLabelRequest(label: label.trim()),
        );
    ref.invalidate(peopleProvider);
    messenger.showSnackBar(SnackBar(content: Text(l10n.peopleLabelSaved)));
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
}

/// The label's dialog, which owns its text while it's open.
class _LabelDialog extends StatefulWidget {
  const _LabelDialog({required this.label});

  final String label;

  @override
  State<_LabelDialog> createState() => _LabelDialogState();
}

class _LabelDialogState extends State<_LabelDialog> {
  late final _text = TextEditingController(text: widget.label);

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      title: Text(l10n.peopleLabel),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.peopleLabelAbout,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s12),
          TextField(
            controller: _text,
            autofocus: true,
            maxLength: 60,
            textCapitalization: TextCapitalization.sentences,
            onSubmitted: (text) => Navigator.pop(context, text),
          ),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
        ),
        TextButton(
          onPressed: () => Navigator.pop(context, _text.text),
          child: Text(l10n.peopleLabelSave),
        ),
      ],
    );
  }
}

/// Add someone (FR-SHR-02): the code and its link, to copy or send, and
/// making a new one with its ask.
class _CodeCard extends ConsumerWidget {
  const _CodeCard({required this.code});

  final PeopleResponseCode? code;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final value = code?.code;
    final messenger = ScaffoldMessenger.of(context);
    Future<void> copy(String text) async {
      await Clipboard.setData(ClipboardData(text: text));
      messenger.showSnackBar(SnackBar(content: Text(l10n.peopleCopied)));
    }

    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (value == null)
            Text(l10n.peopleMakeCodeAbout, style: TokenText.body)
          else ...[
            Text(l10n.peopleCodeAbout, style: muted),
            const SizedBox(height: TokenSpace.s12),
            SelectableText(
              value,
              style: TokenText.displayL.copyWith(letterSpacing: 2),
            ),
            const SizedBox(height: TokenSpace.s4),
            Text(codeLink(value), style: muted),
            const SizedBox(height: TokenSpace.s12),
            // Held up to be scanned in person: dark on white, as scanners
            // read best.
            Center(
              child: Container(
                padding: const EdgeInsets.all(TokenSpace.s12),
                decoration: BoxDecoration(
                  color: Colors.white,
                  borderRadius: BorderRadius.circular(TokenRadius.tile),
                ),
                child: QrImageView(
                  data: codeLink(value),
                  size: 200,
                  semanticsLabel: l10n.peopleQr,
                ),
              ),
            ),
            const SizedBox(height: TokenSpace.s12),
            Text(
              l10n.peopleAsksFor(
                [
                  for (final c in code?.categories ?? const <PeopleAsk>[])
                    c.name ?? '',
                  if (code?.body == true) l10n.sharingBody,
                ].join(', '),
              ),
              style: muted,
            ),
            const SizedBox(height: TokenSpace.s8),
            Wrap(
              spacing: TokenSpace.s8,
              children: [
                TextButton.icon(
                  icon: const Icon(LucideIcons.copy, size: 16),
                  label: Text(l10n.peopleCopyCode),
                  onPressed: () => copy(value),
                ),
                TextButton.icon(
                  icon: const Icon(LucideIcons.share2, size: 16),
                  label: Text(l10n.peopleSendLink),
                  onPressed: () => SharePlus.instance.share(
                    ShareParams(
                      text: l10n.peopleSendText(value, codeLink(value)),
                    ),
                  ),
                ),
              ],
            ),
          ],
          const SizedBox(height: TokenSpace.s8),
          OutlinedButton(
            onPressed: () => showAppSheet<void>(
              context: context,
              isScrollControlled: true,
              useSafeArea: true,
              builder: (_) => _NewCodeSheet(current: code),
            ),
            child: Text(
              value == null ? l10n.peopleMakeCode : l10n.peopleMakeNewCode,
            ),
          ),
        ],
      ),
    );
  }
}

/// Make a code, with its ask: a suggestion only (FR-SHR-02).
class _NewCodeSheet extends ConsumerStatefulWidget {
  const _NewCodeSheet({required this.current});

  final PeopleResponseCode? current;

  @override
  ConsumerState<_NewCodeSheet> createState() => _NewCodeSheetState();
}

class _NewCodeSheetState extends ConsumerState<_NewCodeSheet> {
  late Set<String> _keys = {
    for (final c in widget.current?.categories ?? const <PeopleAsk>[]) ?c.key,
  };
  late bool _body = widget.current?.body ?? false;
  bool _saving = false;
  String? _problem;

  Future<void> _make() async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _saving = true;
      _problem = null;
    });
    try {
      await ref
          .read(apiProvider)
          .people
          .postPeopleCode(
            body: PeopleCodeRequest(categoryKeys: [..._keys], body: _body),
          );
      ref.invalidate(peopleProvider);
      if (mounted) Navigator.pop(context);
    } on Object catch (error) {
      setState(() {
        _saving = false;
        _problem = ApiProblem.from(error).message(l10n);
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final options = ref.watch(askOptionsProvider).value ?? const [];
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(l10n.peopleAskFor, style: TokenText.title),
        const SizedBox(height: TokenSpace.s12),
        for (final option in options)
          if (option.key case final key?)
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              title: Text(option.name ?? key),
              value: _keys.contains(key),
              onChanged: (_) => setState(() {
                _keys = {..._keys};
                if (!_keys.remove(key)) _keys.add(key);
              }),
            ),
        CheckboxListTile(
          contentPadding: EdgeInsets.zero,
          title: Text(l10n.sharingBody),
          value: _body,
          onChanged: (on) => setState(() => _body = on ?? false),
        ),
        const SizedBox(height: TokenSpace.s8),
        Text(
          widget.current == null
              ? l10n.peopleAskSuggestion
              : '${l10n.peopleAskSuggestion} ${l10n.peopleOldCode}',
          style: muted,
        ),
        if (_problem != null) ...[
          const SizedBox(height: TokenSpace.s12),
          ErrorMessage(_problem!),
        ],
        const SizedBox(height: TokenSpace.s16),
        Row(
          mainAxisAlignment: MainAxisAlignment.end,
          children: [
            TextButton(
              onPressed: () => Navigator.pop(context),
              child: Text(l10n.privacyCancel),
            ),
            const SizedBox(width: TokenSpace.s8),
            FilledButton(
              onPressed: _keys.isEmpty || _saving ? null : _make,
              child: Text(l10n.peopleMakeTheCode),
            ),
          ],
        ),
      ],
    );
  }
}

/// The Manager terms (FR-SHR-11), agreed before a code can be made.
class _TermsCard extends ConsumerStatefulWidget {
  const _TermsCard({required this.profile});

  final ManagerProfileResponse profile;

  @override
  ConsumerState<_TermsCard> createState() => _TermsCardState();
}

class _TermsCardState extends ConsumerState<_TermsCard> {
  bool _saving = false;

  Future<void> _agree() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _saving = true);
    try {
      await ref
          .read(apiProvider)
          .people
          .postMeManagerTerms(
            body: ManagerTermsRequest(version: widget.profile.termsVersion),
          );
      ref.invalidate(managerProvider);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.peopleTermsTitle, style: TokenText.title),
          const SizedBox(height: TokenSpace.s8),
          Text(l10n.peopleTermsBody, style: TokenText.body),
          const SizedBox(height: TokenSpace.s12),
          FilledButton(
            onPressed: _saving ? null : _agree,
            child: Text(l10n.peopleTermsAgree),
          ),
        ],
      ),
    );
  }
}

/// The name and title people see (FR-SHR-01).
class _ProfileCard extends ConsumerStatefulWidget {
  const _ProfileCard({required this.profile});

  final ManagerProfileResponse profile;

  @override
  ConsumerState<_ProfileCard> createState() => _ProfileCardState();
}

class _ProfileCardState extends ConsumerState<_ProfileCard> {
  late final _name = TextEditingController(text: widget.profile.displayName);
  late final _title = TextEditingController(text: widget.profile.title);
  bool _saving = false;

  @override
  void dispose() {
    _name.dispose();
    _title.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _saving = true);
    try {
      await ref
          .read(apiProvider)
          .people
          .patchMeManager(
            body: ManagerProfileUpdate(
              displayName: _name.text.trim(),
              title: _title.text.trim(),
            ),
          );
      ref.invalidate(managerProvider);
      messenger.showSnackBar(SnackBar(content: Text(l10n.peopleSaved)));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final suggestions = widget.profile.titleSuggestions ?? const <String>[];
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          TextField(
            controller: _name,
            maxLength: 60,
            decoration: InputDecoration(labelText: l10n.peopleName),
            onChanged: (_) => setState(() {}),
          ),
          Autocomplete<String>(
            initialValue: TextEditingValue(text: _title.text),
            optionsBuilder: (value) => suggestions.where(
              (s) => s.toLowerCase().contains(value.text.toLowerCase()),
            ),
            onSelected: (s) => setState(() => _title.text = s),
            fieldViewBuilder: (context, controller, focus, submit) => TextField(
              controller: controller,
              focusNode: focus,
              maxLength: 60,
              decoration: InputDecoration(labelText: l10n.peopleRole),
              onChanged: (text) => setState(() => _title.text = text),
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          Align(
            alignment: AlignmentDirectional.centerEnd,
            child: FilledButton(
              onPressed:
                  _saving ||
                      _name.text.trim().isEmpty ||
                      (_name.text.trim() == widget.profile.displayName &&
                          _title.text.trim() == widget.profile.title)
                  ? null
                  : _save,
              child: Text(l10n.sharingSave),
            ),
          ),
        ],
      ),
    );
  }
}
