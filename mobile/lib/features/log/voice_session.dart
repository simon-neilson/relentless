import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import 'speech.dart';

enum VoiceProblem {
  /// No microphone permission, or the phone can't recognise speech.
  unavailable,

  /// Listening started but failed, such as no speech heard.
  failed,
}

/// The cue that marks talking starting, stopping, and the words being sent
/// (FR-NLI-07): a light tick with the system click, or a lighter tick for
/// [sent].
void voiceCue({bool sent = false}) {
  unawaited(
    sent ? HapticFeedback.selectionClick() : HapticFeedback.lightImpact(),
  );
  unawaited(SystemSound.play(SystemSoundType.click));
}

/// One go at talking (FR-NLI-07): listening with a live transcript, then the
/// words, which [onHeard] sends or puts in the composer to edit. Hold to talk
/// ends on release; tap to talk ends on a pause of [pause] or a second tap.
/// [voiceCue] marks the start and the stop.
class VoiceSession extends ChangeNotifier {
  VoiceSession({
    required this._recogniser,
    required this.pause,
    required this.onHeard,
  });

  final SpeechRecogniser _recogniser;

  /// The pause that ends a message (`voice.pauseMs`).
  Duration Function() pause;

  /// What was said, once listening ends with any words.
  final void Function(String words) onHeard;

  bool _listening = false;
  bool _starting = false;
  String _words = '';
  double _level = 0;
  VoiceProblem? _problem;

  bool get listening => _listening;

  /// The words so far, while listening.
  String get words => _words;

  /// The sound level, for the waveform: 0 to 1.
  double get level => _level;

  VoiceProblem? get problem => _problem;

  Future<void> start() async {
    if (_listening || _starting) return;
    _starting = true;
    _problem = null;
    notifyListeners();
    try {
      if (!await _recogniser.initialize()) {
        _problem = VoiceProblem.unavailable;
        return;
      }
      _words = '';
      _level = 0;
      _listening = true;
      voiceCue();
      await _recogniser.listen(
        pauseFor: pause(),
        onWords: _heard,
        onStopped: _finish,
        onLevel: _onLevel,
        onError: (_) {
          _problem = VoiceProblem.failed;
          notifyListeners();
        },
      );
    } on Object {
      _listening = false;
      _problem = VoiceProblem.failed;
    } finally {
      _starting = false;
      notifyListeners();
    }
  }

  /// Stops listening and uses what was heard.
  Future<void> stop() async {
    if (!_listening) return;
    await _recogniser.stop();
    _finish();
  }

  /// Stops listening and throws the words away.
  Future<void> cancel() async {
    if (!_listening) return;
    _listening = false;
    _words = '';
    await _recogniser.cancel();
    notifyListeners();
  }

  void dismissProblem() {
    _problem = null;
    notifyListeners();
  }

  void _heard(String words, bool isFinal) {
    if (!_listening) return;
    _words = words;
    notifyListeners();
    if (isFinal) _finish();
  }

  void _onLevel(double level) {
    // The plugin reports roughly −2 to 10 dB; the waveform wants 0 to 1.
    _level = ((level + 2) / 12).clamp(0, 1).toDouble();
    notifyListeners();
  }

  void _finish() {
    if (!_listening) return;
    _listening = false;
    voiceCue();
    final words = _words.trim();
    _words = '';
    if (words.isNotEmpty) _problem = null;
    notifyListeners();
    if (words.isNotEmpty) onHeard(words);
  }
}
