import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:speech_to_text/speech_to_text.dart';

/// Speech to text, on the phone (FR-NLI-07). Behind an interface so widget
/// tests use a fake.
abstract interface class SpeechRecogniser {
  /// Gets ready, asking for the microphone the first time. False when the
  /// phone can't recognise speech or the person said no.
  Future<bool> initialize();

  /// Listens until a pause of [pauseFor], reporting the words so far to
  /// [onWords] as they come, then the final words with `isFinal` set.
  /// [onStopped] fires when listening ends for any reason; [onLevel] gives
  /// the sound level, for the waveform.
  Future<void> listen({
    required Duration pauseFor,
    required void Function(String words, bool isFinal) onWords,
    required void Function() onStopped,
    void Function(double level)? onLevel,
    void Function(String error)? onError,
  });

  /// Stops listening; the words heard so far come as the final result.
  Future<void> stop();

  /// Stops listening and throws the words away.
  Future<void> cancel();
}

final speechRecogniserProvider = Provider<SpeechRecogniser>(
  (ref) => PluginSpeechRecogniser(),
);

/// Android's own recogniser through the `speech_to_text` plugin, on the
/// device in Australian English: the audio never leaves the phone.
class PluginSpeechRecogniser implements SpeechRecogniser {
  final _speech = SpeechToText();
  void Function()? _onStopped;
  void Function(String error)? _onError;

  static const _locale = 'en_AU';

  @override
  Future<bool> initialize() => _speech.initialize(
    onStatus: (status) {
      if (status == SpeechToText.doneStatus ||
          status == SpeechToText.notListeningStatus) {
        _onStopped?.call();
      }
    },
    onError: (error) {
      _onError?.call(error.errorMsg);
      if (error.permanent) _onStopped?.call();
    },
  );

  @override
  Future<void> listen({
    required Duration pauseFor,
    required void Function(String words, bool isFinal) onWords,
    required void Function() onStopped,
    void Function(double level)? onLevel,
    void Function(String error)? onError,
  }) {
    _onStopped = onStopped;
    _onError = onError;
    return _speech.listen(
      onResult: (result) => onWords(result.recognizedWords, result.finalResult),
      onSoundLevelChange: onLevel,
      listenOptions: SpeechListenOptions(
        localeId: _locale,
        pauseFor: pauseFor,
        listenFor: const Duration(minutes: 2),
        partialResults: true,
        onDevice: true,
        listenMode: ListenMode.dictation,
        cancelOnError: true,
      ),
    );
  }

  @override
  Future<void> stop() => _speech.stop();

  @override
  Future<void> cancel() => _speech.cancel();
}
