// Generates the app's design tokens from docs/design/tokens.json (SPEC D18).
//
//   dart run tool/generate_design_tokens.dart
//
// Run it from mobile/ after changing tokens.json. It writes:
//   lib/theme/tokens.g.dart                            Dart constants for the theme and widgets
//   android/app/src/main/res/values/tokens_colors.xml  colours for the launcher icon and system splash
//   android/wear/src/main/res/values/tokens_colors.xml the same, for the watch app's theme
//
// CI runs it and fails if any of them changes, so the generated code always matches tokens.json.
import 'dart:convert';
import 'dart:io';

const _tokensPath = '../docs/design/tokens.json';
const _dartPath = 'lib/theme/tokens.g.dart';
const _androidPath = 'android/app/src/main/res/values/tokens_colors.xml';

/// The watch app's copy of the same colours (SPEC §8.9).
const _wearPath = 'android/wear/src/main/res/values/tokens_colors.xml';

void main() {
  final tokens =
      jsonDecode(File(_tokensPath).readAsStringSync()) as Map<String, dynamic>;

  File(_dartPath).writeAsStringSync(_DartWriter(tokens).write());
  final format = Process.runSync('dart', ['format', _dartPath]);
  if (format.exitCode != 0) {
    stderr.write(format.stderr);
    exit(format.exitCode);
  }

  File(_androidPath).writeAsStringSync(_androidColors(tokens));
  File(_wearPath).writeAsStringSync(_androidColors(tokens));
  stdout.writeln('Wrote $_dartPath, $_androidPath and $_wearPath');
}

/// A colour token: either "#RRGGBB" or {"value": "#RRGGBB", "opacity": 0.05, ...}.
class _Colour {
  _Colour(this.hex, this.opacity);

  factory _Colour.parse(Object token) => token is String
      ? _Colour(token, 1)
      : _Colour(
          (token as Map)['value'] as String,
          ((token['opacity'] ?? 1) as num).toDouble(),
        );

  final String hex;
  final double opacity;

  int get _alpha => (opacity * 255).round();
  String get _rgb => hex.substring(1).toUpperCase();
  String get _argb =>
      _alpha.toRadixString(16).padLeft(2, '0').toUpperCase() + _rgb;

  String get dart => 'Color(0x$_argb)';
  String get android => '#$_argb';
  String get description =>
      opacity == 1 ? hex : '$hex at ${(opacity * 100).round()}%';
}

class _DartWriter {
  _DartWriter(this.tokens);

  final Map<String, dynamic> tokens;
  final _out = StringBuffer();

  String write() {
    _out.writeln('// GENERATED CODE. Do not edit by hand.');
    _out.writeln(
      '// Source: docs/design/tokens.json '
      '(${tokens['name']} ${tokens['version']}).',
    );
    _out.writeln(
      '// Regenerate with: dart run tool/generate_design_tokens.dart',
    );
    _out.writeln();
    _out.writeln("import 'package:flutter/animation.dart';");
    _out.writeln("import 'package:flutter/painting.dart';");
    _out.writeln();
    _out.writeln("import 'elliptical_gradient_transform.dart';");
    _colours();
    _gradients();
    _text();
    _numbers(
      'TokenRadius',
      'Corner radii (`radius`).',
      tokens['radius'] as Map,
    );
    _space();
    _numbers('TokenLayout', 'Layout (`layout`).', tokens['layout'] as Map);
    _glows();
    _motion();
    _splash();
    return _out.toString();
  }

  void _class(String name, String doc, void Function() body) {
    _out.writeln();
    _out.writeln('/// $doc');
    _out.writeln('abstract final class $name {');
    body();
    _out.writeln('}');
  }

  void _const(String type, String name, String value, [String? doc]) {
    if (doc != null) _out.writeln('  /// $doc');
    _out.writeln('  static const $type $name = $value;');
  }

  void _colours() {
    _class('TokenColors', 'Colours (`color`). Translucent tokens carry their opacity in the alpha channel.', () {
      void walk(String prefix, Map<String, dynamic> node, String path) {
        node.forEach((key, value) {
          final name = _camel(prefix, key);
          final tokenPath = path.isEmpty ? key : '$path.$key';
          final isColour =
              value is String || (value is Map && value.containsKey('value'));
          if (isColour) {
            final colour = _Colour.parse(value as Object);
            _const(
              'Color',
              name,
              colour.dart,
              '`$tokenPath`: ${colour.description}',
            );
            if (value is Map) {
              // Companion values such as a glass blur or a border width.
              for (final extra in value.cast<String, Object>().entries) {
                if (extra.key == 'value' || extra.key == 'opacity') continue;
                _const(
                  'double',
                  _camel(name, extra.key),
                  _double(extra.value as num),
                  '`$tokenPath.${extra.key}`',
                );
              }
            }
          } else {
            walk(name, value as Map<String, dynamic>, tokenPath);
          }
        });
      }

      walk('', tokens['color'] as Map<String, dynamic>, '');
    });
  }

  void _gradients() {
    final gradients = tokens['gradient'] as Map<String, dynamic>;
    final brand = gradients['brand'] as Map<String, dynamic>;
    final screen = gradients['screen'] as Map<String, dynamic>;

    _class('TokenGradients', 'Gradients (`gradient`).', () {
      _const(
        'List<Color>',
        'brandColors',
        _stopColours(brand),
        '`gradient.brand` colours.',
      );
      _const(
        'List<double>',
        'brandStops',
        _stopPositions(brand),
        '`gradient.brand` stop positions.',
      );
      _const(
        'LinearGradient',
        'brand',
        'LinearGradient(colors: brandColors, stops: brandStops)',
        'The brand gradient, running left to right. Rotate it with `begin` and `end` for other directions.',
      );

      final center = (screen['center'] as List).cast<num>();
      final radius = (screen['radius'] as List).cast<num>();
      _const(
        'RadialGradient',
        'screen',
        'RadialGradient('
            'center: Alignment(${_double(center[0] * 2 - 1)}, ${_double(center[1] * 2 - 1)}), '
            'radius: 0.5, '
            'colors: ${_stopColours(screen)}, '
            'stops: ${_stopPositions(screen)}, '
            'transform: EllipticalGradientTransform('
            'center: Offset(${_double(center[0])}, ${_double(center[1])}), '
            'radiusX: ${_double(radius[0])}, radiusY: ${_double(radius[1])}, baseRadius: 0.5),'
            ')',
        '`gradient.screen`: the background of every full screen, an ellipse '
            '${(radius[0] * 100).round()}% wide and ${(radius[1] * 100).round()}% tall '
            'centred at (${(center[0] * 100).round()}%, ${(center[1] * 100).round()}%).',
      );
    });
  }

  String _stopColours(Map<String, dynamic> gradient) =>
      '[${[for (final stop in gradient['stops'] as List) _Colour.parse(stop['color'] as String).dart].join(', ')}]';

  String _stopPositions(Map<String, dynamic> gradient) =>
      '[${[for (final stop in gradient['stops'] as List) _double(stop['at'] as num)].join(', ')}]';

  void _text() {
    final fonts = tokens['font'] as Map<String, dynamic>;
    final types = tokens['type'] as Map<String, dynamic>;
    final tabular = fonts['numeric'] == 'tabular';

    _class(
      'TokenFonts',
      'Font families (`font`), as declared in pubspec.yaml.',
      () {
        _const('String', 'display', "'${fonts['display']}'");
        _const('String', 'body', "'${fonts['body']}'");
      },
    );

    _class(
      'TokenText',
      'Text styles (`type`). Colour comes from the theme. '
          '${tabular ? 'Every style uses tabular figures.' : ''}',
      () {
        types.forEach((name, value) {
          final style = value as Map<String, dynamic>;
          final size = style['size'] as num;
          final family = style['font'] == 'display'
              ? 'TokenFonts.display'
              : 'TokenFonts.body';
          final args = [
            'fontFamily: $family',
            'fontSize: ${_double(size)}',
            'fontWeight: FontWeight.w${style['weight']}',
            if (style['lineHeight'] != null)
              'height: ${_double(style['lineHeight'] as num)}',
            // tokens.json gives tracking in em; Flutter wants logical pixels.
            if (style['tracking'] != null)
              'letterSpacing: ${_double((style['tracking'] as num) * size)}',
            if (tabular) 'fontFeatures: [FontFeature.tabularFigures()]',
          ];
          _const(
            'TextStyle',
            name,
            'TextStyle(${args.join(', ')})',
            '`type.$name`: ${style['font']} $size / ${style['weight']}'
                '${style['case'] == 'upper' ? ', in capitals (see [${name}Uppercase])' : ''}.',
          );
          if (style['case'] == 'upper') {
            _const(
              'bool',
              '${name}Uppercase',
              'true',
              'Show [$name] text in capitals.',
            );
          }
        });
      },
    );
  }

  void _numbers(String className, String doc, Map<dynamic, dynamic> values) {
    _class(className, doc, () {
      values.forEach(
        (key, value) => _const('double', key as String, _double(value as num)),
      );
    });
  }

  void _space() {
    _class('TokenSpace', 'The spacing scale (`space`).', () {
      for (final value in (tokens['space'] as List).cast<num>()) {
        _const('double', 's$value', _double(value));
      }
    });
  }

  void _glows() {
    _class('TokenGlow', 'Soft glows (`glow`), used instead of drop shadows.', () {
      (tokens['glow'] as Map<String, dynamic>).forEach((name, value) {
        final glow = value as Map<String, dynamic>;
        final colour = _Colour(
          glow['color'] as String,
          (glow['opacity'] as num).toDouble(),
        );
        _const(
          'BoxShadow',
          name,
          'BoxShadow(color: ${colour.dart}, blurRadius: ${_double(glow['blur'] as num)})',
          '`glow.$name`: ${colour.description}, ${glow['blur']} px blur.',
        );
      });
    });
  }

  void _motion() {
    final motion = tokens['motion'] as Map<String, dynamic>;
    final ease = (motion['ease'] as List).cast<num>().map(_double).join(', ');
    final emphasized = (motion['emphasized'] as List)
        .cast<num>()
        .map(_double)
        .join(', ');
    _class('TokenMotion', 'Durations and easing (`motion`).', () {
      _const(
        'Duration',
        'fast',
        _duration(motion['fastMs'] as num),
        'Presses and toggles.',
      );
      _const(
        'Duration',
        'base',
        _duration(motion['baseMs'] as num),
        'Cards appearing, sheet changes.',
      );
      _const(
        'Duration',
        'slow',
        _duration(motion['slowMs'] as num),
        'Screen transitions, chart redraws.',
      );
      _const(
        'Duration',
        'soft',
        _duration(motion['softMs'] as num),
        'Unhurried changes: a goal slipping, a missed day (motion by mood).',
      );
      _const(
        'Duration',
        'reveal',
        _duration(motion['revealMs'] as num),
        'A chart drawing in, a hero figure counting to its value.',
      );
      _const(
        'Duration',
        'stagger',
        _duration(motion['staggerMs'] as num),
        'The gap between cards rising in, one after another.',
      );
      _const('Cubic', 'ease', 'Cubic($ease)', 'The standard easing curve.');
      _const(
        'Cubic',
        'emphasized',
        'Cubic($emphasized)',
        'Fast out, long settle: wins, fills and draw-ins. Never overshoots.',
      );
    });
  }

  void _splash() {
    _class('TokenSplash', 'The splash timeline (`splash`, DESIGN.md §5).', () {
      (tokens['splash'] as Map<String, dynamic>).forEach((key, value) {
        if (value is num) {
          _const(
            'Duration',
            key.replaceFirst(RegExp(r'Ms$'), ''),
            _duration(value),
          );
          return;
        }
        (value as Map<String, dynamic>).forEach((field, number) {
          final isTime = field.endsWith('Ms');
          final name = _camel(
            key,
            isTime ? field.replaceFirst(RegExp(r'Ms$'), '') : field,
          );
          if (isTime) {
            _const('Duration', name, _duration(number as num));
          } else {
            _const('double', name, _double(number as num));
          }
        });
      });
    });
  }
}

String _androidColors(Map<String, dynamic> tokens) {
  final out = StringBuffer()
    ..writeln('<?xml version="1.0" encoding="utf-8"?>')
    ..writeln(
      '<!-- GENERATED from docs/design/tokens.json. Do not edit by hand.',
    )
    ..writeln(
      '     Regenerate with: dart run tool/generate_design_tokens.dart -->',
    )
    ..writeln('<resources>');

  void walk(String prefix, Map<String, dynamic> node) {
    node.forEach((key, value) {
      final name = _snake(prefix, key);
      if (value is String || (value is Map && value.containsKey('value'))) {
        out.writeln(
          '    <color name="$name">${_Colour.parse(value as Object).android}</color>',
        );
      } else {
        walk(name, value as Map<String, dynamic>);
      }
    });
  }

  walk('', tokens['color'] as Map<String, dynamic>);
  final brand = (tokens['gradient'] as Map)['brand'] as Map<String, dynamic>;
  final stops = brand['stops'] as List;
  for (var i = 0; i < stops.length; i++) {
    out.writeln(
      '    <color name="gradient_brand_$i">${_Colour.parse(stops[i]['color'] as String).android}</color>',
    );
  }
  out.writeln('</resources>');
  return out.toString();
}

String _camel(String prefix, String key) =>
    prefix.isEmpty ? key : prefix + key[0].toUpperCase() + key.substring(1);

String _snake(String prefix, String key) {
  final snake = key.replaceAllMapped(
    RegExp('[A-Z]'),
    (m) => '_${m[0]!.toLowerCase()}',
  );
  return prefix.isEmpty ? snake : '${prefix}_$snake';
}

/// A Dart literal for [value], rounded to 4 decimal places to drop floating-point noise.
String _double(num value) {
  final text = double.parse(value.toStringAsFixed(4)).toString();
  return text.endsWith('.0') ? text.substring(0, text.length - 2) : text;
}

String _duration(num ms) => 'Duration(milliseconds: ${ms.toInt()})';
