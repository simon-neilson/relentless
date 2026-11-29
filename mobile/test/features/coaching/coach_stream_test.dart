import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/coaching/coach_stream.dart';

void main() {
  Stream<String> lines(String text) => Stream.fromIterable(text.split('\n'));

  test('reads each kind of event the backend streams', () async {
    final events = await CoachStreams.parseEvents(
      lines(
        'event:phase\ndata:{"phase":"CHECKING_DATA"}\n\n'
        'event:text\ndata:{"delta":"Down 0.6 kg"}\n\n'
        'event:reset\ndata:{}\n\n'
        'event:something-new\ndata:{}\n\n'
        'event:error\ndata:{"code":"REFUSED","message":"Nope."}\n\n',
      ),
    ).toList();

    expect(events, hasLength(4));
    expect((events[0] as CoachPhase).phase, 'CHECKING_DATA');
    expect((events[1] as CoachText).delta, 'Down 0.6 kg');
    expect(events[2], isA<CoachReset>());
    expect((events[3] as CoachFailed).code, 'REFUSED');
  });

  test('a reset drops the text so far, and done ends the run', () async {
    final runs = await follow(
      Stream.fromIterable(const [
        CoachText('A step on the way'),
        CoachReset(),
        CoachText('The answer'),
      ]),
    ).toList();

    // The stream ended without done: the app says the connection dropped.
    expect(runs[3].text, 'The answer');
    expect(runs.last.problem?.code, 'OFFLINE');
  });

  test('a problem before the stream starts is kept for the screen', () async {
    final runs = await follow(
      Stream<CoachEvent>.error(const CoachProblem('BUDGET_PAUSED', 'Paused.')),
    ).toList();

    expect(runs.last.problem?.code, 'BUDGET_PAUSED');
    expect(runs.last.running, isFalse);
  });
}
