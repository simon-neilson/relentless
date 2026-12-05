import 'dart:io';

import '../../helpers/api_spec.dart';

import 'dart:ui' as ui;

import 'package:flutter_test/flutter_test.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/trends/body_energy_chart.dart';

import '../../helpers/fake_stats.dart';

/// A characterization test for the body and energy chart's painter (FR-TRD-03
/// to FR-TRD-05): every drawing call it makes, for a spread of lines, windows
/// and zooms, compared with a committed trace. It pins what the chart draws
/// without depending on how text anti-aliases, so it runs on any platform.
///
/// When the chart changes on purpose, regenerate the trace with
/// `flutter test test/features/trends/body_energy_painter_test.dart --update-goldens`.
void main() {
  const tracePath = 'test/features/trends/body_energy_painter_trace.txt';

  ChartResponse chart(
    String window, {
    void Function(Map<String, Object?>)? edit,
  }) {
    final json = FakeStats().chart(window);
    edit?.call(json);
    return ChartResponse.fromJson(apiJson('ChartResponse', json));
  }

  final scenarios = <String, (ChartResponse, Set<ChartLine>, double, double)>{
    'every line, 90 days': (chart('last:90'), ChartLine.values.toSet(), 0, 1),
    'weight with a goal, 180 days': (
      chart(
        'last:180',
        edit: (json) => (json['targets']! as List).add({
          'name': 'Goal',
          'metric': 'weight.trend',
          'comparator': 'atMost',
          'value': 80,
          'unit': 'kg',
        }),
      ),
      {ChartLine.weight},
      0,
      1,
    ),
    'deficit and BMR, zoomed, low confidence flagged': (
      chart(
        'last:60',
        edit: (json) {
          final days = json['days']! as List;
          for (var i = 0; i < days.length; i += 5) {
            (days[i] as Map<String, Object?>)['bmrLowConfidence'] = true;
          }
        },
      ),
      {ChartLine.deficit, ChartLine.bmr},
      0.3,
      0.6,
    ),
    'waist, a week': (chart('last:7'), {ChartLine.waist}, 0, 1),
    'weight and deficit, one day': (
      chart('last:1'),
      {ChartLine.weight, ChartLine.deficit},
      0,
      1,
    ),
    'nothing shown': (chart('last:30'), const <ChartLine>{}, 0, 1),
  };

  setUpAll(() => initializeDateFormatting('en_AU'));

  test('the painter draws what the committed trace says', () {
    final trace = StringBuffer();
    for (final MapEntry(key: name, value: (data, lines, start, end))
        in scenarios.entries) {
      trace.writeln('== $name');
      final canvas = _TraceCanvas(trace);
      BodyEnergyPainter(
        chart: data,
        lines: lines,
        start: start,
        end: end,
        labels: const ChartLabels(),
      ).paint(canvas, const Size(360, 230));
    }
    final file = File(tracePath);
    if (autoUpdateGoldenFiles || !file.existsSync()) {
      file.writeAsStringSync(trace.toString());
    }
    expect(
      trace.toString(),
      file.readAsStringSync(),
      reason:
          'The chart draws differently. If that is intended, regenerate '
          'the trace with --update-goldens.',
    );
  });
}

/// A canvas that writes down every call, with numbers rounded so the trace is
/// stable.
class _TraceCanvas implements Canvas {
  _TraceCanvas(this.out);

  final StringBuffer out;

  @override
  dynamic noSuchMethod(Invocation invocation) {
    final name = invocation.memberName.toString().replaceAll(
      RegExp(r'Symbol\("|"\)'),
      '',
    );
    final args = invocation.positionalArguments.map(_describe).join(', ');
    out.writeln('$name($args)');
    return null;
  }

  static String _n(num v) => v.toStringAsFixed(2);

  static String _describe(Object? a) => switch (a) {
    final Offset o => '(${_n(o.dx)}, ${_n(o.dy)})',
    final Rect r =>
      'rect(${_n(r.left)}, ${_n(r.top)}, ${_n(r.right)}, ${_n(r.bottom)})',
    final Paint p =>
      'paint(${p.color.toARGB32().toRadixString(16)}, ${_n(p.strokeWidth)}, '
          '${p.style.name}, ${p.strokeCap.name}${p.shader == null ? '' : ', shader'})',
    final Path path => _path(path),
    final ui.Paragraph p => 'text(${_n(p.width)} × ${_n(p.height)})',
    final num v => _n(v),
    _ => '$a',
  };

  static String _path(Path path) {
    final b = path.getBounds();
    var length = 0.0;
    var contours = 0;
    for (final m in path.computeMetrics()) {
      length += m.length;
      contours++;
    }
    return 'path(${_n(b.left)}, ${_n(b.top)}, ${_n(b.right)}, ${_n(b.bottom)}; '
        '$contours contours, ${_n(length)} long)';
  }
}
