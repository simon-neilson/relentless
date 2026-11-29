import 'package:relentless/features/log/speech.dart';

/// Stands in for the phone's speech recogniser. A test calls [hear] for the
/// words as they're recognised, and [hear] with `isFinal` for the pause that
/// ends them.
class FakeSpeechRecogniser implements SpeechRecogniser {
  /// False acts as if the microphone permission was refused.
  bool available = true;

  int initialized = 0;
  bool listening = false;
  bool cancelled = false;

  /// The pause it was asked to listen for.
  Duration? pauseFor;

  void Function(String words, bool isFinal)? _onWords;
  void Function()? _onStopped;

  @override
  Future<bool> initialize() async {
    initialized++;
    return available;
  }

  @override
  Future<void> listen({
    required Duration pauseFor,
    required void Function(String words, bool isFinal) onWords,
    required void Function() onStopped,
    void Function(double level)? onLevel,
    void Function(String error)? onError,
  }) async {
    this.pauseFor = pauseFor;
    _onWords = onWords;
    _onStopped = onStopped;
    listening = true;
    onLevel?.call(6);
  }

  /// The recogniser heard [words] so far, or in the end when [isFinal].
  void hear(String words, {bool isFinal = false}) {
    _onWords?.call(words, isFinal);
    if (isFinal) _end();
  }

  void _end() {
    listening = false;
    _onStopped?.call();
  }

  @override
  Future<void> stop() async => _end();

  @override
  Future<void> cancel() async {
    cancelled = true;
    listening = false;
  }
}
