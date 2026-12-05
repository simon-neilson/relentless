import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;

/// Starts the app afresh: every provider, every screen and the router are
/// thrown away and built again, so nothing an account loaded outlives its
/// session. The session calls it whenever a session ends (FR-ACC-02).
final accountRestartProvider = Provider<void Function()>((ref) => () {});

/// Whether this run of the app followed [accountRestartProvider], so the
/// splash doesn't play again.
final accountRestartedProvider = Provider<bool>((ref) => false);

/// The app's [ProviderScope], built again from nothing each time a session
/// ends. Anything kept in memory for an account (a provider's answer, a
/// screen's state, where the router was) goes with it, so the next person to
/// sign in starts at home with nothing of the last one's.
class AccountScope extends StatefulWidget {
  const AccountScope({
    super.key,
    this.overrides = const [],
    required this.child,
  });

  final List<Override> overrides;
  final Widget child;

  @override
  State<AccountScope> createState() => _AccountScopeState();
}

class _AccountScopeState extends State<AccountScope> {
  int _run = 0;

  void _restart() {
    if (mounted) setState(() => _run++);
  }

  @override
  Widget build(BuildContext context) => ProviderScope(
    key: ValueKey(_run),
    overrides: [
      ...widget.overrides,
      accountRestartProvider.overrideWithValue(_restart),
      accountRestartedProvider.overrideWithValue(_run > 0),
    ],
    child: widget.child,
  );
}
