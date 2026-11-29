import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';
import 'screen_background.dart';

/// The layout for sign-in, registration and consent: a title, an optional
/// intro, then the content, scrolling when the text is large (NFR-UX-05).
class FormPage extends StatelessWidget {
  const FormPage({
    super.key,
    required this.title,
    this.intro,
    required this.children,
    this.leading,
  });

  final String title;
  final String? intro;
  final List<Widget> children;

  /// Shown above the title, such as a back button.
  final Widget? leading;

  @override
  Widget build(BuildContext context) {
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          child: ListView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenLayout.screenPaddingTop,
              TokenLayout.screenPaddingX,
              TokenSpace.s28,
            ),
            children: [
              ?leading,
              Semantics(
                header: true,
                child: Text(title, style: TokenText.displayL),
              ),
              if (intro != null) ...[
                const SizedBox(height: TokenSpace.s10),
                Text(
                  intro!,
                  style: TokenText.body.copyWith(color: TokenColors.textMuted),
                ),
              ],
              const SizedBox(height: TokenSpace.s24),
              ...children,
            ],
          ),
        ),
      ),
    );
  }
}
