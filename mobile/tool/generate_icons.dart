// Generates the app icon's vector sources (DESIGN.md §9).
//
//   dart run tool/generate_icons.dart
//
// Run it from mobile/, or run tool/gen_icons.sh, which also renders the PNGs. It
// draws the brand ring and the mark (the R and its full stop) from
// lib/ui/brand_geometry.dart, in the colours of docs/design/tokens.json, and writes:
//   ../docs/design/icon/*.svg                    the sources, one per asset
//   ../web/public/favicon.svg                    the web's favicon, the same as icon.svg
//   android/app/src/main/res/drawable/ic_*.xml   the same shapes as vector drawables
//   android/wear/src/main/res/drawable/ic_launcher_*.xml   the watch app's icon, the same
//
// SVG has no sweep gradient, so the ring's gradient is a fan of thin wedges
// behind a mask in the shape of the arc. Android has one, so the drawables use it.
import 'dart:convert';
import 'dart:io';
import 'dart:math' as math;

import 'package:relentless/ui/brand_geometry.dart';

const _tokensPath = '../docs/design/tokens.json';
const _svgDir = '../docs/design/icon';
const _favicon = '../web/public/favicon.svg';
const _drawableDir = 'android/app/src/main/res/drawable';
const _wearDrawableDir = 'android/wear/src/main/res/drawable';

/// The adaptive icon's canvas, in dp. Launchers show the middle [_visible] dp
/// and may mask it down to a circle [_safeZone] dp across.
const _canvas = 108.0;
const _visible = 72.0;
const _safeZone = 66.0;

/// The ring on the launcher icon. Heavier than the splash's ring (8 on 132),
/// so it still reads at 48 dp.
const _iconRing = _Ring(centre: _canvas / 2, radius: 24.5, stroke: 6);
const _iconMarkSize = 40.0;

/// The ring on the notification icon, on a 24 dp canvas with 1 dp of padding.
const _statRing = _Ring(centre: 12, radius: 9.6, stroke: 2.3);
const _statMarkSize = 15.5;

/// The system splash icon, on Android's 288 dp canvas. The ring and mark are
/// the sizes the Flutter splash draws them, so one takes over from the other
/// without anything moving.
const _splashCanvas = 288.0;
const _splashRing = _Ring(centre: _splashCanvas / 2, radius: 62, stroke: 8);
const _splashMarkSize = 132 * BrandGeometry.markInRing;

/// The legacy launcher icon: 48 dp, with the artwork in a rounded square.
const _legacyCanvas = 48.0;
const _legacyInset = 2.0;
const _legacyCorner = 10.0;

const _top = -90.0;
const _wedges = 180;

late final _Tokens _tokens;

void main() {
  _tokens = _Tokens.read();
  _checkSafeZone();

  final launcher = _Artwork(_iconRing, _iconMarkSize);
  final stat = _Artwork(_statRing, _statMarkSize);
  final splash = _Artwork(_splashRing, _splashMarkSize);

  final svgs = {
    'icon_background.svg': _svg(_canvas, _svgBackground('bg')),
    'icon_foreground.svg': _svg(_canvas, launcher.svg('fg', track: true)),
    'icon_monochrome.svg': _svg(_canvas, launcher.svgMono()),
    'icon.svg': _svg(
      _visible,
      _svgBackground('bg') + launcher.svg('fg', track: true),
      viewBox: _visibleBox,
    ),
    'icon_legacy.svg': _svg(_legacyCanvas, _svgLegacy(launcher)),
    'icon_notification.svg': _svg(24, stat.svgMono()),
    'icon_splash.svg': _svg(
      _splashCanvas,
      splash.svg('splash', track: true, arc: false),
    ),
  };
  final drawables = {
    'ic_launcher_background.xml': _vector(
      _canvas,
      _androidBackground(),
      comment: 'The adaptive icon\'s background: midnight, with the light at the top.',
    ),
    'ic_launcher_foreground.xml': _vector(
      _canvas,
      launcher.android(track: true),
      comment:
          'The adaptive icon\'s foreground: the brand ring, drawn to '
          '${(_tokens.ringEnd * 100).round()}%, round the mark.\n'
          '     Everything sits inside the ${_safeZone.round()} dp safe zone.',
    ),
    'ic_launcher_monochrome.xml': _vector(
      _canvas,
      launcher.androidMono(),
      comment:
          'The themed icon (Android 13+): the foreground\'s shapes in one '
          'colour, which Android tints.',
    ),
    'ic_stat_relentless.xml': _vector(
      24,
      stat.androidMono(),
      comment:
          'The notification small icon: the ring and mark as a white '
          'silhouette, which Android tints.',
    ),
    'ic_splash.xml': _vector(
      _splashCanvas,
      splash.android(track: true, arc: false),
      comment:
          'The system splash icon (Android 12+): the mark inside the ring\'s '
          'track, at the size and place the\n'
          '     Flutter splash draws them in its first frame. The ring then '
          'draws itself round the mark.',
    ),
  };

  Directory(_svgDir).createSync(recursive: true);
  for (final MapEntry(key: name, value: content) in svgs.entries) {
    File('$_svgDir/$name').writeAsStringSync(content);
  }
  File(_favicon).writeAsStringSync(svgs['icon.svg']!);
  for (final MapEntry(key: name, value: content) in drawables.entries) {
    File('$_drawableDir/$name').writeAsStringSync(content);
    // The watch app has the phone's launcher icon (SPEC §8.9).
    if (name.startsWith('ic_launcher_')) {
      File('$_wearDrawableDir/$name').writeAsStringSync(content);
    }
  }
  stdout.writeln(
    'Wrote ${svgs.length} SVGs to $_svgDir, the favicon to $_favicon and '
    '${drawables.length} drawables to $_drawableDir',
  );
}

/// The ring must stay inside the circle every launcher mask keeps.
void _checkSafeZone() {
  final outer = _iconRing.radius + _iconRing.stroke / 2;
  if (outer > _safeZone / 2) {
    stderr.writeln('The ring (radius $outer) leaves the safe zone.');
    exit(1);
  }
}

// ---------------------------------------------------------------------------
// Tokens
// ---------------------------------------------------------------------------

class _Tokens {
  _Tokens(Map<String, dynamic> json)
    : bgBase = _hex(json, ['color', 'bg', 'base']),
      stop = _hex(json, ['color', 'accent', 'blue']),
      bgDeep = _hex(json, ['color', 'bg', 'deep']),
      bgGlow = _hex(json, ['color', 'bg', 'glow']),
      trackOpacity = (_at(json, [
        'color',
        'surface',
        'track',
        'opacity',
      ]) as num).toDouble(),
      trackColour = _at(json, ['color', 'surface', 'track', 'value']) as String,
      brand = [
        for (final stop in (_at(json, [
          'gradient',
          'brand',
          'stops',
        ]) as List<dynamic>).cast<Map<String, dynamic>>())
          _Stop((stop['at'] as num).toDouble(), stop['color'] as String),
      ],
      ringEnd = (_at(json, ['splash', 'ringDraw', 'endFraction']) as num)
          .toDouble();

  factory _Tokens.read() => _Tokens(
    jsonDecode(File(_tokensPath).readAsStringSync()) as Map<String, dynamic>,
  );

  final String bgBase;
  final String bgDeep;
  final String bgGlow;

  /// The mark's full stop: `accent.blue`.
  final String stop;
  final String trackColour;
  final double trackOpacity;
  final List<_Stop> brand;

  /// How far round the ring is drawn, as a fraction of a full turn.
  final double ringEnd;

  static Object _at(Map<String, dynamic> json, List<String> path) {
    Object node = json;
    for (final key in path) {
      node = (node as Map<String, dynamic>)[key] as Object;
    }
    return node;
  }

  static String _hex(Map<String, dynamic> json, List<String> path) =>
      (_at(json, path) as String).toUpperCase();

  /// The brand gradient's colour at [t], from 0 to 1.
  String brandAt(double t) {
    final clamped = t.clamp(0.0, 1.0);
    for (var i = 1; i < brand.length; i++) {
      final from = brand[i - 1];
      final to = brand[i];
      if (clamped <= to.at) {
        final local = (clamped - from.at) / (to.at - from.at);
        final channels = [
          for (var c = 0; c < 3; c++)
            (from.channel(c) + (to.channel(c) - from.channel(c)) * local)
                .round(),
        ];
        return '#${channels.map((c) => c.toRadixString(16).padLeft(2, '0')).join().toUpperCase()}';
      }
    }
    return brand.last.colour;
  }

  /// #AARRGGBB, as Android writes a translucent colour.
  String get trackArgb {
    final alpha = (trackOpacity * 255)
        .round()
        .toRadixString(16)
        .padLeft(2, '0');
    return '#${alpha.toUpperCase()}${trackColour.substring(1).toUpperCase()}';
  }
}

class _Stop {
  _Stop(this.at, String colour) : colour = colour.toUpperCase();

  final double at;
  final String colour;

  int channel(int index) =>
      int.parse(colour.substring(1 + index * 2, 3 + index * 2), radix: 16);
}

// ---------------------------------------------------------------------------
// Geometry
// ---------------------------------------------------------------------------

class _Ring {
  const _Ring({
    required this.centre,
    required this.radius,
    required this.stroke,
  });

  /// The centre, on both axes: every canvas is square.
  final double centre;

  /// To the middle of the stroke.
  final double radius;
  final double stroke;

  double get sweep => 360 * _tokens.ringEnd;

  /// How far the round caps reach past the arc's ends, in degrees, with half a
  /// degree to spare. The gradient starts and ends this far outside the arc, so
  /// the first cap stays blue instead of wrapping round to white.
  double get capReach => _degrees(math.asin(stroke / 2 / radius)) + 0.5;

  /// The angle the gradient covers.
  double get gradientSpan => sweep + 2 * capReach;

  /// A point on the ring. Angles are in degrees, clockwise from three o'clock.
  String point(double degrees, {double? radius, double turnedBy = 0}) {
    final angle = _radians(degrees - turnedBy);
    final r = radius ?? this.radius;
    return '${_n(centre + r * math.cos(angle))},'
        '${_n(centre + r * math.sin(angle))}';
  }

  /// The arc, from the top clockwise. [turnedBy] draws it for a canvas that is
  /// itself turned that many degrees.
  String arcPath({double turnedBy = 0}) =>
      'M${point(_top, turnedBy: turnedBy)} '
      'A${_n(radius)},${_n(radius)} 0 ${sweep > 180 ? 1 : 0},1 '
      '${point(_top + sweep, turnedBy: turnedBy)}';

  /// The whole circle, as two half turns.
  String get circlePath =>
      'M${point(_top)} '
      'A${_n(radius)},${_n(radius)} 0 1,1 ${point(_top + 180)} '
      'A${_n(radius)},${_n(radius)} 0 1,1 ${point(_top)}';
}

/// The ring with the mark inside it.
class _Artwork {
  _Artwork(this.ring, this.markSize);

  final _Ring ring;
  final double markSize;

  double get _markOrigin => ring.centre - markSize / 2;
  double _m(double unit) => _markOrigin + unit * markSize;
  double get _markStroke => BrandGeometry.markStroke * markSize;

  /// The R: up the stem, round the bowl and back, then the leg.
  String get markPath {
    final stem = _n(_m(BrandGeometry.markStemX));
    final top = _n(_m(BrandGeometry.markTop));
    final bottom = _n(_m(BrandGeometry.markBottom));
    final waist = _n(_m(BrandGeometry.markWaist));
    final turn = _n(_m(BrandGeometry.markBowlTurnX));
    final radius = _n(BrandGeometry.markBowlRadius * markSize);
    return 'M$stem,$bottom L$stem,$top L$turn,$top '
        'A$radius,$radius 0 0,1 $turn,$waist L$stem,$waist '
        'M${_n(_m(BrandGeometry.markLegStartX))},$waist '
        'L${_n(_m(BrandGeometry.markLegEndX))},$bottom';
  }

  /// The full stop's centre and radius.
  String get _stopX => _n(_m(BrandGeometry.markStopX));
  String get _stopY => _n(_m(BrandGeometry.markStopY));
  String get _stopRadius => _n(BrandGeometry.markStopRadius * markSize);

  /// The full stop as a path, for Android: two half circles.
  String get stopPath {
    final r = BrandGeometry.markStopRadius * markSize;
    final left = _n(_m(BrandGeometry.markStopX) - r);
    final right = _n(_m(BrandGeometry.markStopX) + r);
    return 'M$left,$_stopY A$_stopRadius,$_stopRadius 0 1,1 $right,$_stopY '
        'A$_stopRadius,$_stopRadius 0 1,1 $left,$_stopY Z';
  }

  String _svgStop(String colour) =>
      '  <circle cx="$_stopX" cy="$_stopY" r="$_stopRadius" fill="$colour"/>\n';

  // --- SVG ---

  String svg(String id, {required bool track, bool arc = true}) {
    final r = ring;
    final out = StringBuffer();
    out.writeln('  <defs>');
    if (arc) {
      out
        ..writeln(
          '    <mask id="$id-arc" maskUnits="userSpaceOnUse" '
          'x="0" y="0" width="${_n(r.centre * 2)}" height="${_n(r.centre * 2)}">',
        )
        ..writeln(
          '      <path d="${r.arcPath()}" fill="none" stroke="#FFFFFF" '
          'stroke-width="${_n(r.stroke)}" stroke-linecap="round"/>',
        )
        ..writeln('    </mask>');
    }
    out.writeln(
      '    <linearGradient id="$id-mark" gradientUnits="userSpaceOnUse" '
      'x1="0" y1="${_n(_m(BrandGeometry.markInkBottom))}" '
      'x2="0" y2="${_n(_m(BrandGeometry.markInkTop))}">',
    );
    for (final stop in _tokens.brand) {
      out.writeln(
        '      <stop offset="${_n(stop.at)}" stop-color="${stop.colour}"/>',
      );
    }
    out
      ..writeln('    </linearGradient>')
      ..writeln('  </defs>');

    if (track) {
      out.writeln(
        '  <circle cx="${_n(r.centre)}" cy="${_n(r.centre)}" '
        'r="${_n(r.radius)}" fill="none" stroke="${_tokens.trackColour}" '
        'stroke-opacity="${_n(_tokens.trackOpacity)}" '
        'stroke-width="${_n(r.stroke)}"/>',
      );
    }
    if (arc) {
      out
        ..writeln(
          '  <!-- The ring: a sweep gradient, as a fan of wedges '
          'behind the arc\'s mask. -->',
        )
        ..writeln('  <g mask="url(#$id-arc)">');
      final from = _top - r.capReach;
      final step = r.gradientSpan / _wedges;
      final reach = r.radius + r.stroke;
      for (var i = 0; i < _wedges; i++) {
        final start = from + i * step;
        // Each wedge runs on under the next one, so no seams show between them.
        final end = start + step * (i == _wedges - 1 ? 1 : 2);
        out.writeln(
          '    <path d="M${_n(r.centre)},${_n(r.centre)} '
          'L${r.point(start, radius: reach)} '
          'L${r.point(end, radius: reach)} Z" '
          'fill="${_tokens.brandAt((i + 0.5) / _wedges)}"/>',
        );
      }
      out.writeln('  </g>');
    }
    out.writeln(
      '  <path d="$markPath" fill="none" stroke="url(#$id-mark)" '
      'stroke-width="${_n(_markStroke)}" stroke-linecap="round" '
      'stroke-linejoin="round"/>',
    );
    out.write(_svgStop(_tokens.stop));
    return out.toString();
  }

  String svgMono() {
    final r = ring;
    return '  <path d="${r.arcPath()}" fill="none" stroke="#FFFFFF" '
        'stroke-width="${_n(r.stroke)}" stroke-linecap="round"/>\n'
        '  <path d="$markPath" fill="none" stroke="#FFFFFF" '
        'stroke-width="${_n(_markStroke)}" stroke-linecap="round" '
        'stroke-linejoin="round"/>\n'
        '${_svgStop('#FFFFFF')}';
  }

  // --- Android ---

  String android({required bool track, bool arc = true}) {
    final r = ring;
    final out = StringBuffer();
    if (track) {
      out.writeln('''
    <!-- The ring's track -->
    <path
        android:pathData="${r.circlePath}"
        android:strokeWidth="${_n(r.stroke)}"
        android:strokeColor="${_tokens.trackArgb}" />
''');
    }
    if (arc) {
      // The sweep gradient starts at three o'clock. Turning the group puts its
      // start just before the arc's first cap; the arc is drawn turned back.
      final turn = _top - r.capReach;
      final scale = r.gradientSpan / 360;
      out.writeln('''
    <!-- The ring: ${(_tokens.ringEnd * 100).round()}% of a turn, clockwise from the top. The group turns the sweep
         gradient so that it starts just before the arc, which keeps the first cap blue. -->
    <group
        android:pivotX="${_n(r.centre)}"
        android:pivotY="${_n(r.centre)}"
        android:rotation="${_n(turn)}">
        <path
            android:pathData="${r.arcPath(turnedBy: turn)}"
            android:strokeWidth="${_n(r.stroke)}"
            android:strokeLineCap="round">
            <aapt:attr name="android:strokeColor">
                <gradient
                    android:centerX="${_n(r.centre)}"
                    android:centerY="${_n(r.centre)}"
                    android:type="sweep">''');
      for (final stop in _tokens.brand) {
        out.writeln(
          '                    <item android:color="${_argb(stop.colour)}" '
          'android:offset="${_n(stop.at * scale, 4)}" />',
        );
      }
      out.writeln('''
                    <item android:color="${_argb(_tokens.brand.last.colour)}" android:offset="1" />
                </gradient>
            </aapt:attr>
        </path>
    </group>
''');
    }
    out.writeln('''
    <!-- The mark: blue at the baseline to white at the top -->
    <path
        android:pathData="$markPath"
        android:strokeWidth="${_n(_markStroke)}"
        android:strokeLineCap="round"
        android:strokeLineJoin="round">
        <aapt:attr name="android:strokeColor">
            <gradient
                android:startX="${_n(ring.centre)}"
                android:startY="${_n(_m(BrandGeometry.markInkBottom))}"
                android:endX="${_n(ring.centre)}"
                android:endY="${_n(_m(BrandGeometry.markInkTop))}"
                android:type="linear">''');
    for (final stop in _tokens.brand) {
      out.writeln(
        '                <item android:color="${_argb(stop.colour)}" '
        'android:offset="${_n(stop.at)}" />',
      );
    }
    out.write('''
            </gradient>
        </aapt:attr>
    </path>

    <!-- The full stop -->
    <path
        android:pathData="$stopPath"
        android:fillColor="${_argb(_tokens.stop)}" />
''');
    return out.toString();
  }

  String androidMono() =>
      '''
    <path
        android:pathData="${ring.arcPath()}"
        android:strokeWidth="${_n(ring.stroke)}"
        android:strokeColor="#FFFFFFFF"
        android:strokeLineCap="round" />
    <path
        android:pathData="$markPath"
        android:strokeWidth="${_n(_markStroke)}"
        android:strokeColor="#FFFFFFFF"
        android:strokeLineCap="round"
        android:strokeLineJoin="round" />
    <path
        android:pathData="$stopPath"
        android:fillColor="#FFFFFFFF" />
''';
}

// ---------------------------------------------------------------------------
// Backgrounds and wrappers
// ---------------------------------------------------------------------------

/// The background's light: `bg.glow` behind the top of the ring, falling away
/// to `bg.base` and then `bg.deep` in the corners.
const _glowCentreY = 40.0;
const _glowRadius = 64.0;
const _glowBaseAt = 0.6;

String _svgBackground(String id) =>
    '''
  <defs>
    <radialGradient id="$id-glow" gradientUnits="userSpaceOnUse" cx="${_n(_canvas / 2)}" cy="${_n(_glowCentreY)}" r="${_n(_glowRadius)}">
      <stop offset="0" stop-color="${_tokens.bgGlow}"/>
      <stop offset="${_n(_glowBaseAt)}" stop-color="${_tokens.bgBase}"/>
      <stop offset="1" stop-color="${_tokens.bgDeep}"/>
    </radialGradient>
  </defs>
  <rect width="${_n(_canvas)}" height="${_n(_canvas)}" fill="url(#$id-glow)"/>
''';

String _androidBackground() =>
    '''
    <path android:pathData="M0,0 H${_n(_canvas)} V${_n(_canvas)} H0 Z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:centerX="${_n(_canvas / 2)}"
                android:centerY="${_n(_glowCentreY)}"
                android:gradientRadius="${_n(_glowRadius)}"
                android:type="radial">
                <item android:color="${_argb(_tokens.bgGlow)}" android:offset="0" />
                <item android:color="${_argb(_tokens.bgBase)}" android:offset="${_n(_glowBaseAt)}" />
                <item android:color="${_argb(_tokens.bgDeep)}" android:offset="1" />
            </gradient>
        </aapt:attr>
    </path>
''';

/// The part of the adaptive canvas a launcher shows.
final _visibleBox =
    '${_n((_canvas - _visible) / 2)} ${_n((_canvas - _visible) / 2)} '
    '${_n(_visible)} ${_n(_visible)}';

/// The legacy icon: the visible part of the adaptive icon, in a rounded square.
String _svgLegacy(_Artwork launcher) {
  final size = _legacyCanvas - 2 * _legacyInset;
  return '''
  <defs>
    <clipPath id="shape">
      <rect x="${_n(_legacyInset)}" y="${_n(_legacyInset)}" width="${_n(size)}" height="${_n(size)}" rx="${_n(_legacyCorner)}"/>
    </clipPath>
  </defs>
  <g clip-path="url(#shape)">
    <svg x="${_n(_legacyInset)}" y="${_n(_legacyInset)}" width="${_n(size)}" height="${_n(size)}" viewBox="$_visibleBox">
${_indent(_svgBackground('bg') + launcher.svg('fg', track: true), 4)}    </svg>
  </g>
''';
}

String _svg(double size, String body, {String? viewBox}) =>
    '<?xml version="1.0" encoding="UTF-8"?>\n'
    '<!-- GENERATED by mobile/tool/generate_icons.dart. Do not edit by hand. -->\n'
    '<svg xmlns="http://www.w3.org/2000/svg" width="${_n(size)}" '
    'height="${_n(size)}" viewBox="${viewBox ?? '0 0 ${_n(size)} ${_n(size)}'}">\n'
    '$body'
    '</svg>\n';

String _vector(double size, String body, {required String comment}) =>
    '''
<?xml version="1.0" encoding="utf-8"?>
<!-- GENERATED by tool/generate_icons.dart. Do not edit by hand.
     $comment -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="${_n(size)}dp"
    android:height="${_n(size)}dp"
    android:viewportWidth="${_n(size)}"
    android:viewportHeight="${_n(size)}">
${body.trimRight()}
</vector>
''';

String _indent(String text, int spaces) => text
    .split('\n')
    .map((line) => line.isEmpty ? line : '${' ' * spaces}$line')
    .join('\n');

String _argb(String hex) => '#FF${hex.substring(1).toUpperCase()}';

double _radians(double degrees) => degrees * math.pi / 180;
double _degrees(double radians) => radians * 180 / math.pi;

/// A number with no more decimals than it needs.
String _n(double value, [int places = 3]) {
  var text = value.toStringAsFixed(places);
  if (text.contains('.')) {
    text = text
        .replaceFirst(RegExp(r'0+$'), '')
        .replaceFirst(RegExp(r'\.$'), '');
  }
  return text == '-0' ? '0' : text;
}
