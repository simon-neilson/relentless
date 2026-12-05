import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';

/// The phones and browsers signed in to the account, this one first, then the
/// most recently used.
final signedInDevicesProvider =
    FutureProvider.autoDispose<List<SignedInDevice>>(
      (ref) => ref.watch(apiProvider).auth.getMeSessions(),
    );

/// Signed-in devices (FR-WEB-04, WEB.md §7): every phone and browser signed
/// in, with when it signed in and was last used. Each other one can be signed
/// out, or all of them at once.
class SignedInDevicesScreen extends ConsumerStatefulWidget {
  const SignedInDevicesScreen({super.key});

  @override
  ConsumerState<SignedInDevicesScreen> createState() =>
      _SignedInDevicesScreenState();
}

class _SignedInDevicesScreenState extends ConsumerState<SignedInDevicesScreen> {
  /// A sign-out is on its way, so the buttons wait for it.
  bool _busy = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final devices = ref.watch(signedInDevicesProvider);
    final list = devices.value ?? const <SignedInDevice>[];
    final others = [
      for (final device in list)
        if (device.current != true && device.id != null) device,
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
          title: Text(l10n.devicesTitle),
        ),
        body: RefreshIndicator(
          onRefresh: () => ref.refresh(signedInDevicesProvider.future),
          child: ListView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s8,
              TokenLayout.screenPaddingX,
              TokenSpace.s24,
            ).clearSystemBar(context),
            children: [
              Text(
                l10n.devicesIntro,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
              const SizedBox(height: TokenSpace.s16),
              switch (devices) {
                AsyncValue(hasValue: true) => GlassCard(
                  padding: EdgeInsets.zero,
                  child: Column(
                    children: [
                      for (final (index, device) in list.indexed) ...[
                        if (index > 0) const Divider(height: 1),
                        _DeviceRow(
                          device: device,
                          busy: _busy,
                          onSignOut: () => _signOut(context, [device]),
                        ),
                      ],
                    ],
                  ),
                ),
                AsyncValue(:final error?) => ErrorMessage(
                  ApiProblem.from(error).message(l10n),
                ),
                _ => const Center(
                  child: Padding(
                    padding: EdgeInsets.all(TokenSpace.s24),
                    child: CircularProgressIndicator(),
                  ),
                ),
              },
              if (others.isNotEmpty) ...[
                const SizedBox(height: TokenSpace.s16),
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: OutlinedButton.icon(
                    onPressed: _busy
                        ? null
                        : () => _signOut(context, others, everywhere: true),
                    icon: const Icon(LucideIcons.logOut, size: 18),
                    label: Text(l10n.devicesSignOutOthers),
                  ),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }

  /// Signs [devices] out, after asking when it's all the others.
  Future<void> _signOut(
    BuildContext context,
    List<SignedInDevice> devices, {
    bool everywhere = false,
  }) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    if (everywhere) {
      final sure = await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: Text(l10n.devicesSignOutOthersTitle(devices.length)),
          content: Text(l10n.devicesSignOutOthersBody),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(context).pop(false),
              child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
            ),
            TextButton(
              onPressed: () => Navigator.of(context).pop(true),
              child: Text(l10n.devicesSignOutConfirm),
            ),
          ],
        ),
      );
      if (sure != true || !mounted) return;
    }
    setState(() => _busy = true);
    final api = ref.read(apiProvider).auth;
    Object? failed;
    for (final device in devices) {
      try {
        await api.deleteMeSessionsById(id: device.id!);
      } on Object catch (error) {
        // Already signed out elsewhere: that's what was wanted.
        if (ApiProblem.from(error).status != 404) failed = error;
      }
    }
    if (!mounted) return;
    setState(() => _busy = false);
    ref.invalidate(signedInDevicesProvider);
    messenger.showSnackBar(
      SnackBar(
        content: Text(
          failed == null
              ? l10n.devicesSignedOut(devices.length)
              : ApiProblem.from(failed).message(l10n),
        ),
      ),
    );
  }
}

class _DeviceRow extends StatelessWidget {
  const _DeviceRow({
    required this.device,
    required this.busy,
    required this.onSignOut,
  });

  final SignedInDevice device;
  final bool busy;
  final VoidCallback onSignOut;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final label = device.label ?? '';
    return ListTile(
      leading: Icon(
        device.kind == SignedInDeviceKind.app
            ? LucideIcons.smartphone
            : LucideIcons.monitor,
      ),
      title: Text(label),
      subtitle: Text(deviceLine(l10n, device, DateTime.now())),
      trailing: device.current == true
          ? Text(
              l10n.devicesThisOne,
              style: TokenText.bodyS.copyWith(color: TokenColors.statusGood),
            )
          : TextButton(
              onPressed: busy ? null : onSignOut,
              child: Text(
                l10n.signOut,
                semanticsLabel: l10n.devicesSignOutOne(label),
              ),
            ),
    );
  }
}

/// "Signed in 2 Dec · used 5 minutes ago", as the web shows it.
String deviceLine(AppLocalizations l10n, SignedInDevice device, DateTime now) {
  final parts = <String>[];
  if (device.signedInAt case final at?) {
    final local = at.toLocal();
    final format = local.year == now.year
        ? DateFormat('d MMM')
        : DateFormat('d MMM yyyy');
    parts.add(l10n.devicesSignedIn(format.format(local)));
  }
  if (device.lastUsedAt case final at?) {
    parts.add(l10n.devicesUsed(_ago(l10n, now.difference(at.toLocal()))));
  }
  return parts.join(' · ');
}

String _ago(AppLocalizations l10n, Duration since) {
  if (since.inMinutes < 1) return l10n.devicesJustNow;
  if (since.inHours < 1) return l10n.devicesMinutesAgo(since.inMinutes);
  if (since.inDays < 1) return l10n.devicesHoursAgo(since.inHours);
  return l10n.devicesDaysAgo(since.inDays);
}
