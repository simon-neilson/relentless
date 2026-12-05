import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import '../../theme/tokens.g.dart';

/// Where a chat's toasts show, such as "Logged … · Undo": along the top of
/// [child], so they cover neither the composer below it nor the newest
/// message, which sits at the bottom by the composer.
///
/// Give [scaffoldKey] and show a toast with that scaffold's context; a
/// context above this widget would show it over the composer instead.
class ToastArea extends StatelessWidget {
  const ToastArea({super.key, required this.scaffoldKey, required this.child});

  final GlobalKey<ScaffoldState> scaffoldKey;
  final Widget child;

  /// Room kept for the toast at the top: a one or two line toast fits.
  static const toastRoom = 88.0;

  @override
  Widget build(BuildContext context) {
    // The composer below takes the keyboard and the system bar, so this
    // area's bottom edge is the composer's top.
    final media = MediaQuery.of(context)
        .removeViewInsets(removeBottom: true)
        .removePadding(removeBottom: true)
        .removeViewPadding(removeBottom: true);
    final theme = Theme.of(context);
    return LayoutBuilder(
      builder: (context, constraints) {
        final fromBottom = math.max(
          TokenSpace.s8,
          constraints.maxHeight - toastRoom,
        );
        return MediaQuery(
          data: media,
          child: Theme(
            data: theme.copyWith(
              snackBarTheme: theme.snackBarTheme.copyWith(
                insetPadding: EdgeInsets.fromLTRB(
                  TokenLayout.screenPaddingX,
                  TokenSpace.s8,
                  TokenLayout.screenPaddingX,
                  fromBottom,
                ),
              ),
            ),
            child: ScaffoldMessenger(
              child: Scaffold(
                key: scaffoldKey,
                backgroundColor: Colors.transparent,
                resizeToAvoidBottomInset: false,
                body: child,
              ),
            ),
          ),
        );
      },
    );
  }
}
