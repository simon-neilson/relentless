import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// Keeps bottom-anchored content clear of the phone's navigation bar and the
/// keyboard (DESIGN.md §3, "Bottom insets").
///
/// The app draws edge to edge (`main.dart`), so the phone's navigation bar,
/// the gesture pill or the three buttons, sits over the bottom of every full
/// screen and every sheet. The background runs under it; buttons and the last
/// line of a list must not. Use one of these rather than adding the inset by
/// hand:
///
/// * a full screen's scroll view: `padding: …copyWith(…).clearSystemBar(context)`
///   or `EdgeInsets.fromLTRB(…).clearSystemBar(context)`;
/// * a footer pinned under content: [BottomActionBar];
/// * a bottom sheet: [showAppSheet], which clears the bar and the keyboard
///   for everything inside it.
///
/// Inside the app's tabs the bottom bar already sits above the phone's, and
/// the inset reads as zero there, so these are safe to use anywhere.
extension ClearSystemBar on EdgeInsets {
  /// This padding, plus the height of the phone's navigation bar at the
  /// bottom.
  EdgeInsets clearSystemBar(BuildContext context) =>
      copyWith(bottom: bottom + systemBarInset(context));
}

/// How much of the bottom of the screen the phone's navigation bar covers
/// here. Zero inside a [showAppSheet] or under the app's bottom bar, and zero
/// while the keyboard is up (the keyboard covers the bar).
double systemBarInset(BuildContext context) =>
    MediaQuery.paddingOf(context).bottom;

/// The one way to open a bottom sheet (DESIGN.md §3, "Bottom insets").
///
/// It is [showModalBottomSheet] with the top kept clear of the status bar,
/// and everything [builder] builds kept above the phone's navigation bar and
/// the keyboard. The sheet's surface still runs to the bottom edge. Inside,
/// the bar and the keyboard read as zero, so content doesn't pad for them
/// again.
Future<T?> showAppSheet<T>({
  required BuildContext context,
  required WidgetBuilder builder,
  bool isScrollControlled = false,
  bool useRootNavigator = false,
  bool useSafeArea = true,
  bool? showDragHandle,
  Color? backgroundColor,
  ShapeBorder? shape,
}) {
  return showModalBottomSheet<T>(
    context: context,
    isScrollControlled: isScrollControlled,
    useRootNavigator: useRootNavigator,
    useSafeArea: useSafeArea,
    showDragHandle: showDragHandle,
    backgroundColor: backgroundColor,
    shape: shape,
    builder: (context) => SheetInsets(child: Builder(builder: builder)),
  );
}

/// Pads a sheet's content above the phone's navigation bar or the keyboard,
/// whichever is taller, and tells the content both are gone. [showAppSheet]
/// puts it around every sheet.
class SheetInsets extends StatelessWidget {
  const SheetInsets({super.key, required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    // `padding` already leaves out what the keyboard covers, so together
    // they are whichever of the bar and the keyboard is taller.
    final bottom =
        MediaQuery.viewInsetsOf(context).bottom +
        MediaQuery.paddingOf(context).bottom;
    return Padding(
      padding: EdgeInsets.only(bottom: bottom),
      child: MediaQuery.removeViewInsets(
        context: context,
        removeBottom: true,
        child: Builder(
          builder: (context) => MediaQuery.removePadding(
            context: context,
            removeBottom: true,
            child: child,
          ),
        ),
      ),
    );
  }
}

/// A footer pinned under a screen's or a sheet's content, holding its main
/// action (DESIGN.md §3, "Bottom insets"). It sits above the phone's
/// navigation bar, with the screen's side padding.
class BottomActionBar extends StatelessWidget {
  const BottomActionBar({
    super.key,
    required this.child,
    this.padding = const EdgeInsets.fromLTRB(
      TokenLayout.screenPaddingX,
      TokenSpace.s8,
      TokenLayout.screenPaddingX,
      TokenSpace.s12,
    ),
  });

  final Widget child;

  /// Around [child], before the navigation bar is added at the bottom.
  final EdgeInsets padding;

  @override
  Widget build(BuildContext context) {
    return Padding(padding: padding.clearSystemBar(context), child: child);
  }
}

/// Keeps room for the keyboard only while a text field has focus.
///
/// Android can leave the keyboard's inset behind after the keyboard has gone,
/// until the app restarts: every screen then stops where the keyboard's top
/// was, with nothing below it. The keyboard only opens for a focused text
/// field, so with none focused this reads the keyboard as gone, and gives
/// the phone's navigation bar its room back. The app wraps everything in it.
class KeyboardInsetGuard extends StatefulWidget {
  const KeyboardInsetGuard({super.key, required this.child});

  final Widget child;

  @override
  State<KeyboardInsetGuard> createState() => _KeyboardInsetGuardState();
}

class _KeyboardInsetGuardState extends State<KeyboardInsetGuard> {
  // Read after the first frame: when the app starts afresh after a session
  // ends, the focused field belongs to the tree on its way out.
  bool _typing = false;

  /// Whether the focused widget is a text field, or inside one.
  static bool typingNow() {
    final focused = FocusManager.instance.primaryFocus?.context;
    if (focused == null || !focused.mounted) return false;
    return focused.widget is EditableText ||
        focused.findAncestorWidgetOfExactType<EditableText>() != null;
  }

  @override
  void initState() {
    super.initState();
    FocusManager.instance.addListener(_focusChanged);
    WidgetsBinding.instance.addPostFrameCallback((_) => _focusChanged());
  }

  @override
  void dispose() {
    FocusManager.instance.removeListener(_focusChanged);
    super.dispose();
  }

  void _focusChanged() {
    final typing = typingNow();
    if (typing != _typing && mounted) setState(() => _typing = typing);
  }

  @override
  Widget build(BuildContext context) {
    final media = MediaQuery.of(context);
    if (_typing || media.viewInsets.bottom == 0) return widget.child;
    return MediaQuery(
      data: media.copyWith(
        viewInsets: media.viewInsets.copyWith(bottom: 0),
        // The keyboard took the navigation bar's share of the padding.
        padding: media.padding.copyWith(bottom: media.viewPadding.bottom),
      ),
      child: widget.child,
    );
  }
}
