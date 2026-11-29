import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// What the splash leaves behind when it hands over.
class SplashHandoverState {
  const SplashHandoverState({this.finished = false, this.ring});

  /// The splash has handed over. The app lock waits for this, so the lock
  /// screen never covers the splash.
  final bool finished;

  /// Where the splash's ring was on screen. The welcome tour starts its ring
  /// there, so the two join up without a cut (NFR-UX-07).
  final Rect? ring;
}

final splashHandoverProvider =
    NotifierProvider<SplashHandover, SplashHandoverState>(SplashHandover.new);

class SplashHandover extends Notifier<SplashHandoverState> {
  @override
  SplashHandoverState build() => const SplashHandoverState();

  void leave({Rect? ring}) =>
      state = SplashHandoverState(finished: true, ring: ring);

  /// Returns the ring's rectangle once, then forgets it.
  Rect? takeRing() {
    final ring = state.ring;
    state = const SplashHandoverState(finished: true);
    return ring;
  }
}
