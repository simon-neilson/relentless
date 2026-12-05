import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';
import 'package:mobile_scanner/mobile_scanner.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';

/// Scans a manager's QR code (FR-SHR-02), and pops with the code it holds.
/// The QR holds the code's link, `…/share/{code}`, or the bare code.
class ScanCodeScreen extends StatefulWidget {
  const ScanCodeScreen({super.key});

  @override
  State<ScanCodeScreen> createState() => _ScanCodeScreenState();
}

class _ScanCodeScreenState extends State<ScanCodeScreen> {
  final _controller = MobileScannerController(
    formats: const [BarcodeFormat.qrCode],
  );
  bool _done = false;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _found(BarcodeCapture capture) {
    if (_done) return;
    for (final barcode in capture.barcodes) {
      final code = codeFromScan(barcode.rawValue);
      if (code != null) {
        _done = true;
        context.pop(code);
        return;
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(
        backgroundColor: Colors.transparent,
        leading: IconButton(
          icon: const Icon(LucideIcons.x),
          tooltip: MaterialLocalizations.of(context).closeButtonTooltip,
          onPressed: context.pop,
        ),
        title: Text(l10n.sharingScanTitle),
      ),
      body: MobileScanner(
        controller: _controller,
        onDetect: _found,
        errorBuilder: (context, error) => Center(
          child: Padding(
            padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
            child: Text(
              l10n.sharingScanNoCamera,
              textAlign: TextAlign.center,
              style: TokenText.body,
            ),
          ),
        ),
      ),
      bottomNavigationBar: BottomActionBar(
        child: Text(
          l10n.sharingScanHint,
          textAlign: TextAlign.center,
          style: TokenText.body.copyWith(color: TokenColors.textMuted),
        ),
      ),
    );
  }
}

/// The code in what a QR held: the code from a `/share/{code}` link, or the
/// text itself when it looks like a bare code. Null for anything else.
String? codeFromScan(String? raw) {
  final text = raw?.trim();
  if (text == null || text.isEmpty) return null;
  final uri = Uri.tryParse(text);
  if (uri != null && uri.hasScheme) {
    final segments = uri.pathSegments;
    final at = segments.indexOf('share');
    if (at < 0 || at + 1 >= segments.length) return null;
    return Uri.decodeComponent(segments[at + 1]).toUpperCase();
  }
  return RegExp(r'^[A-Za-z0-9-]{4,20}$').hasMatch(text)
      ? text.toUpperCase()
      : null;
}
