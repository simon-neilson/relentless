import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';

/// The settings the Log tab follows (SPEC Appendix B), with their defaults
/// from the backend's defaults.yml until the server answers.
class LogSettings {
  const LogSettings({
    this.undoSeconds = 10,
    this.voiceAutoSend = true,
    this.voicePauseMs = 1200,
  });

  /// How long Undo stays on the toast after a save (`undo.seconds`).
  final int undoSeconds;

  /// Send a spoken message after a pause; off shows it to edit first
  /// (`voice.autoSend`, FR-NLI-07).
  final bool voiceAutoSend;

  /// The pause that ends a spoken message (`voice.pauseMs`).
  final int voicePauseMs;
}

/// Read once when the Log tab opens. A failure keeps the defaults: the tab
/// works without them.
final logSettingsProvider = FutureProvider<LogSettings>((ref) async {
  const defaults = LogSettings();
  try {
    final response = await ref.watch(apiProvider).settings.getSettings();
    final values = {
      for (final setting in response.settings ?? const [])
        setting.key: setting.value,
    };
    return LogSettings(
      undoSeconds:
          (values['undo.seconds'] as num?)?.toInt() ?? defaults.undoSeconds,
      voiceAutoSend:
          values['voice.autoSend'] as bool? ?? defaults.voiceAutoSend,
      voicePauseMs:
          (values['voice.pauseMs'] as num?)?.toInt() ?? defaults.voicePauseMs,
    );
  } on Object {
    return defaults;
  }
});
