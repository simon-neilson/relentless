import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import 'sharing_choices.dart';
import 'sharing_data.dart';

/// Sharing, under Data & privacy (FR-SHR-04): everyone who can see part of
/// the person's record, what they see, since when and when they last looked;
/// change it, stop it, see their looks, or add a code.
class SharingScreen extends ConsumerWidget {
  const SharingScreen({super.key});

  static const _padding = EdgeInsets.fromLTRB(
    TokenLayout.screenPaddingX,
    TokenSpace.s8,
    TokenLayout.screenPaddingX,
    TokenSpace.s24,
  );

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final sharing = ref.watch(sharingProvider);
    final value = sharing.value;
    final room =
        value != null &&
        value.available == true &&
        (value.shares?.length ?? 0) < (value.maxManagers ?? 0);

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.sharingTitle),
        ),
        body: ListView(
          // Without Add a code pinned below, the list clears the
          // navigation bar itself.
          padding: room ? _padding : _padding.clearSystemBar(context),
          children: [
            Text(
              l10n.sharingAbout,
              style: TokenText.body.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenLayout.cardGap),
            ...switch (sharing) {
              AsyncValue(value: final response?) => [
                if (response.available != true &&
                    response.unavailableReason != null) ...[
                  Text(response.unavailableReason!, style: TokenText.bodyS),
                  const SizedBox(height: TokenLayout.cardGap),
                ],
                for (final share in response.shares ?? const <SharingEntry>[])
                  Padding(
                    padding: const EdgeInsets.only(bottom: TokenLayout.cardGap),
                    child: _ShareCard(
                      share: share,
                      categories: response.categories ?? const [],
                    ),
                  ),
                if ((response.shares ?? const []).isEmpty)
                  Text(
                    l10n.sharingNoOne,
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                if (response.available == true && !room)
                  Text(
                    l10n.sharingFull(response.maxManagers ?? 0),
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
              ],
              AsyncValue(value: null, hasValue: true) => [
                Text(l10n.sharingOff, style: TokenText.bodyS),
              ],
              AsyncError(:final error) => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(
                  onPressed: () => ref.invalidate(sharingProvider),
                  child: Text(l10n.tryAgain),
                ),
              ],
              _ => [const Center(child: CircularProgressIndicator())],
            },
          ],
        ),
        bottomNavigationBar: room
            ? BottomActionBar(
                child: FilledButton.icon(
                  icon: const Icon(LucideIcons.plus),
                  label: Text(l10n.sharingAddCode),
                  onPressed: () => context.push(AppRoutes.sharingAdd()),
                ),
              )
            : null,
      ),
    );
  }
}

class _ShareCard extends ConsumerWidget {
  const _ShareCard({required this.share, required this.categories});

  final SharingEntry share;
  final List<SharingCategory> categories;

  static final _day = DateFormat('d MMM yyyy');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final now = ref.watch(clockProvider)();
    final manager = share.manager;
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(LucideIcons.userRound),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(manager?.displayName ?? '', style: TokenText.title),
                    if (manager?.title case final title? when title.isNotEmpty)
                      Text(title, style: muted),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: TokenSpace.s12),
          Text(
            l10n.sharingSees(whatTheySee(l10n, share)),
            style: TokenText.body,
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(
            [
              if (share.since case final since?)
                l10n.sharingSince(_day.format(since.toLocal())),
              lookedWords(l10n, share.lastViewedAt, now),
            ].join(' · '),
            style: muted,
          ),
          const SizedBox(height: TokenSpace.s8),
          Wrap(
            spacing: TokenSpace.s8,
            children: [
              TextButton(
                onPressed: () => _change(context, ref),
                child: Text(l10n.sharingChange),
              ),
              TextButton(
                onPressed: () => _looks(context),
                child: Text(l10n.sharingLooks),
              ),
              TextButton(
                onPressed: () => _stop(context, ref),
                child: Text(l10n.sharingStop),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Future<void> _change(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final saved = await showAppSheet<bool>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => _ChangeSheet(share: share, categories: categories),
    );
    if (saved != true) return;
    ref.invalidate(sharingProvider);
    messenger.showSnackBar(SnackBar(content: Text(l10n.sharingChanged)));
  }

  Future<void> _looks(BuildContext context) => showAppSheet<void>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => _LooksSheet(share: share),
  );

  Future<void> _stop(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final name = share.manager?.displayName ?? '';
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.sharingStopTitle(name)),
        content: Text(l10n.sharingStopBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(l10n.sharingKeep),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(l10n.sharingStop),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    try {
      await ref.read(apiProvider).sharing.deleteMeSharesById(id: share.id!);
      ref.invalidate(sharingProvider);
      messenger.showSnackBar(
        SnackBar(content: Text(l10n.sharingStopped(name))),
      );
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }
}

/// Change what they see (FR-SHR-04): the same switches as when sharing.
class _ChangeSheet extends ConsumerStatefulWidget {
  const _ChangeSheet({required this.share, required this.categories});

  final SharingEntry share;
  final List<SharingCategory> categories;

  @override
  ConsumerState<_ChangeSheet> createState() => _ChangeSheetState();
}

class _ChangeSheetState extends ConsumerState<_ChangeSheet> {
  late Set<String> _chosen = {
    for (final c in widget.share.categories ?? const <SharingCategory>[]) ?c.id,
  };
  late bool _body = widget.share.body ?? false;
  bool _saving = false;
  String? _problem;

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _saving = true;
      _problem = null;
    });
    try {
      await ref
          .read(apiProvider)
          .sharing
          .patchMeSharesById(
            id: widget.share.id!,
            body: SharingUpdateRequest(categoryIds: [..._chosen], body: _body),
          );
      if (mounted) Navigator.pop(context, true);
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
    final nothing = _chosen.isEmpty && !_body;
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(
          l10n.sharingChangeTitle(widget.share.manager?.displayName ?? ''),
          style: TokenText.title,
        ),
        const SizedBox(height: TokenSpace.s16),
        SharingChoices(
          areas: [
            for (final c in widget.categories)
              if (c.id != null) (id: c.id!, name: c.name ?? '', icon: c.icon),
          ],
          chosen: _chosen,
          body: _body,
          onToggle: (id) => setState(() => _chosen = toggled(_chosen, id)),
          onBody: (on) => setState(() => _body = on),
        ),
        if (nothing) ...[
          const SizedBox(height: TokenSpace.s12),
          Text(
            l10n.sharingNothingChosen,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ],
        if (_problem != null) ...[
          const SizedBox(height: TokenSpace.s12),
          ErrorMessage(_problem!),
        ],
        const SizedBox(height: TokenSpace.s16),
        Row(
          mainAxisAlignment: MainAxisAlignment.end,
          children: [
            TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: Text(l10n.privacyCancel),
            ),
            const SizedBox(width: TokenSpace.s8),
            FilledButton(
              onPressed: nothing || _saving ? null : _save,
              child: Text(l10n.sharingSave),
            ),
          ],
        ),
      ],
    );
  }
}

/// Their looks over the last 90 days, by day, time and page (FR-SHR-04).
class _LooksSheet extends ConsumerWidget {
  const _LooksSheet({required this.share});

  final SharingEntry share;

  static final _day = DateFormat('EEE d MMM');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final looks = ref.watch(sharingLooksProvider(share.id!));
    final time = DateFormat.jm();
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
        Text(
          l10n.sharingLooksTitle(share.manager?.displayName ?? ''),
          style: TokenText.title,
        ),
        const SizedBox(height: TokenSpace.s4),
        Text(l10n.sharingLooksAbout, style: muted),
        const SizedBox(height: TokenSpace.s12),
        ...switch (looks) {
          AsyncValue(value: final list?) when list.isEmpty => [
            Text(l10n.sharingNoLooks, style: muted),
          ],
          AsyncValue(value: final list?) => [
            for (final look in list)
              if (look.at case final at?)
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  title: Text(lookedPage(l10n, look.page)),
                  subtitle: Text(_day.format(at.toLocal())),
                  trailing: Text(time.format(at.toLocal()), style: muted),
                ),
          ],
          AsyncError(:final error) => [
            ErrorMessage(ApiProblem.from(error).message(l10n)),
          ],
          _ => [const Center(child: CircularProgressIndicator())],
        },
      ],
    );
  }
}
