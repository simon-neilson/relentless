import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

/// Keeps body photos out of screenshots and the recent-apps preview while
/// one is on screen (FR-PHOTO-09), with Android's FLAG_SECURE (MainActivity.kt).
class SecureWindow extends StatefulWidget {
  const SecureWindow({super.key, required this.child});

  final Widget child;

  static const _channel = MethodChannel('app.relentless/secure_window');

  /// Screens showing photos at once; the flag stays until the last one goes.
  static int _open = 0;

  @override
  State<SecureWindow> createState() => _SecureWindowState();
}

class _SecureWindowState extends State<SecureWindow> {
  @override
  void initState() {
    super.initState();
    if (SecureWindow._open++ == 0) _set('secure');
  }

  @override
  void dispose() {
    if (--SecureWindow._open == 0) _set('plain');
    super.dispose();
  }

  static Future<void> _set(String method) async {
    try {
      await SecureWindow._channel.invokeMethod<bool>(method);
    } on MissingPluginException {
      // Tests and platforms without the channel.
    } on PlatformException {
      // Nothing more can be done; the photo still shows.
    }
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
