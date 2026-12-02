import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/api_problem.dart';
import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';
import '../../../routing/app_routes.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/bottom_insets.dart';
import '../../../ui/error_message.dart';
import '../../../ui/glass_card.dart';
import '../../../ui/gradient_button.dart';
import '../../../ui/screen_background.dart';
import '../../train/session_kinds_providers.dart';
import 'app_usage.dart';
import 'connected_sources.dart';

/// Whether usage access is on. Checked again each time the app comes back
/// from the phone's settings.
final _usageAccessProvider = FutureProvider.autoDispose<bool>(
  (ref) => ref.watch(appUsageProvider).hasAccess(),
);

/// The phone's record of time in apps you name, on its source screen, under
/// what is read and why (FR-SRC-02, FR-SRC-06): usage access first, then the
/// apps you choose, then disconnecting.
class AppUsagePanel extends ConsumerStatefulWidget {
  const AppUsagePanel({super.key, required this.source});

  final SourceView source;

  @override
  ConsumerState<AppUsagePanel> createState() => _AppUsagePanelState();
}

class _AppUsagePanelState extends ConsumerState<AppUsagePanel>
    with WidgetsBindingObserver {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      ref.invalidate(_usageAccessProvider);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final access = ref.watch(_usageAccessProvider).value ?? false;
    final mapping = widget.source.connection?.mapping ?? const [];
    final categories = ref.watch(sessionCategoriesProvider).value ?? const [];
    final muted = TokenText.body.copyWith(color: TokenColors.textMuted);
    if (!access) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(l10n.sourceUsageAccessOff, style: muted),
          const SizedBox(height: TokenSpace.s16),
          GradientButton(
            label: l10n.sourceUsageTurnOn,
            onPressed: () => ref.read(appUsageProvider).openSettings(),
          ),
        ],
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (mapping.isEmpty)
          Text(l10n.sourceUsageNoApps, style: muted)
        else
          GlassCard(
            padding: EdgeInsets.zero,
            child: Column(
              children: [
                for (final item in mapping)
                  ListTile(
                    leading: const Icon(LucideIcons.smartphone),
                    title: Text(item.name),
                    subtitle: Text(
                      kindOf(categories, item.sessionTypeId)?.type.name ?? '',
                    ),
                  ),
              ],
            ),
          ),
        const SizedBox(height: TokenSpace.s16),
        GradientButton(
          label: mapping.isEmpty
              ? l10n.sourceUsageChooseApps
              : l10n.sourceUsageChangeApps,
          onPressed: () =>
              context.push(AppRoutes.sourceApps(widget.source.key ?? '')),
        ),
        if (widget.source.connection != null) ...[
          const SizedBox(height: TokenSpace.s8),
          TextButton(
            onPressed: () => _disconnect(context, l10n),
            child: Text(l10n.sourceDisconnect),
          ),
        ],
      ],
    );
  }

  Future<void> _disconnect(BuildContext context, AppLocalizations l10n) async {
    final delete = await showAppSheet<bool>(
      context: context,
      builder: (context) => Padding(
        padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              l10n.sourceDisconnectTitle(widget.source.name ?? ''),
              style: TokenText.title,
            ),
            const SizedBox(height: TokenSpace.s8),
            Text(l10n.sourceDisconnectBody, style: TokenText.body),
            const SizedBox(height: TokenSpace.s16),
            GradientButton(
              label: l10n.sourceDisconnectKeep,
              onPressed: () => Navigator.of(context).pop(false),
            ),
            const SizedBox(height: TokenSpace.s8),
            TextButton(
              onPressed: () => Navigator.of(context).pop(true),
              child: Text(l10n.sourceDisconnectDelete),
            ),
          ],
        ),
      ),
    );
    if (delete == null) return;
    await ref
        .read(apiProvider)
        .sources
        .deleteSourcesByKeyConnection(
          key: widget.source.key ?? '',
          deleteData: delete,
        );
    ref.invalidate(sourcesProvider);
  }
}

/// Which apps count, and the session type each one's time becomes. An app
/// left on Not read is never read (FR-SRC-06).
class AppUsageAppsScreen extends ConsumerStatefulWidget {
  const AppUsageAppsScreen({super.key, required this.sourceKey});

  final String sourceKey;

  @override
  ConsumerState<AppUsageAppsScreen> createState() => _AppUsageAppsScreenState();
}

class _AppUsageAppsScreenState extends ConsumerState<AppUsageAppsScreen> {
  late final Future<List<UsageApp>> _apps = ref.read(appUsageProvider).apps();

  /// Package to session type id; null or missing is Not read.
  Map<String, String?>? _chosen;
  bool _saving = false;
  String? _error;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final sources = ref.watch(sourcesProvider).value ?? const [];
    final source = sources.where((s) => s.key == widget.sourceKey).firstOrNull;
    _chosen ??= source == null
        ? null
        : {
            for (final item
                in source.connection?.mapping ?? const <SourceMappingItem>[])
              item.label: item.sessionTypeId,
          };
    final categories = ref.watch(sessionCategoriesProvider);
    final types = [
      for (final category in liveCategories(categories.value ?? const []))
        for (final type in category.types ?? const <SessionTypeView>[])
          if (type.archived != true && type.id != null) type,
    ];
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.sourceUsageAppsTitle),
        ),
        body: FutureBuilder<List<UsageApp>>(
          future: _apps,
          builder: (context, snapshot) {
            final apps = snapshot.data;
            if (apps == null || _chosen == null || !categories.hasValue) {
              return const Center(child: CircularProgressIndicator());
            }
            return ListView(
              padding: const EdgeInsets.fromLTRB(
                TokenLayout.screenPaddingX,
                TokenSpace.s8,
                TokenLayout.screenPaddingX,
                TokenSpace.s24,
              ),
              children: [
                Text(
                  types.isEmpty
                      ? l10n.sourceUsageNoTypes
                      : l10n.sourceUsageAppsIntro,
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
                if (_error != null) ...[
                  const SizedBox(height: TokenSpace.s8),
                  ErrorMessage(_error!),
                ],
                const SizedBox(height: TokenSpace.s12),
                for (final app in apps)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(app.name),
                    trailing: DropdownButton<String?>(
                      icon: const Icon(LucideIcons.chevronDown),
                      style: TokenText.body,
                      value: types.any((t) => t.id == _chosen![app.package])
                          ? _chosen![app.package]
                          : null,
                      onChanged: types.isEmpty
                          ? null
                          : (id) => setState(() => _chosen![app.package] = id),
                      items: [
                        DropdownMenuItem<String?>(
                          child: Text(l10n.sourceUsageNotRead),
                        ),
                        for (final type in types)
                          DropdownMenuItem<String?>(
                            value: type.id,
                            child: Text(type.name ?? ''),
                          ),
                      ],
                    ),
                  ),
              ],
            );
          },
        ),
        bottomNavigationBar: BottomActionBar(
          child: GradientButton(
            label: l10n.sourceUsageSave,
            busy: _saving,
            onPressed: _chosen == null ? null : () => _save(l10n),
          ),
        ),
      ),
    );
  }

  Future<void> _save(AppLocalizations l10n) async {
    final apps = await _apps;
    final names = {for (final app in apps) app.package: app.name};
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await ref
          .read(apiProvider)
          .sources
          .putSourcesByKeyConnection(
            key: widget.sourceKey,
            body: ConnectSourceRequest(
              mapping: [
                for (final MapEntry(:key, :value) in _chosen!.entries)
                  if (value != null)
                    SourceMappingItem(
                      label: key,
                      name: names[key] ?? key,
                      sessionTypeId: value,
                    ),
              ],
            ),
          );
      ref.invalidate(sourcesProvider);
      // Read the newly chosen apps now, not at the next open.
      unawaited(
        syncAppUsage(
          ref.read(apiProvider),
          ref.read(appUsageProvider),
        ).catchError((Object _) {}),
      );
      if (mounted) context.pop();
    } catch (e) {
      if (mounted) {
        setState(() {
          _saving = false;
          _error = ApiProblem.from(e).message(l10n);
        });
      }
    }
  }
}
