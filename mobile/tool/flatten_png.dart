// Drops a PNG's alpha channel, onto bg.base, for icons that mustn't have one.
//
//   dart run tool/flatten_png.dart <in.png> <out.png>
//
// The App Store rejects an app icon with an alpha channel, even a fully opaque
// one (DESIGN.md §9), and headless Chrome always writes RGBA.
import 'dart:io';

import 'package:image/image.dart' as img;

void main(List<String> args) {
  if (args.length != 2) {
    stderr.writeln('usage: dart run tool/flatten_png.dart <in.png> <out.png>');
    exit(64);
  }
  final source = img.decodePng(File(args[0]).readAsBytesSync());
  if (source == null) {
    stderr.writeln('flatten_png: ${args[0]} is not a PNG');
    exit(1);
  }
  // bg.base, under anything that isn't fully opaque.
  final flat = img.Image(
    width: source.width,
    height: source.height,
    numChannels: 3,
  );
  img.fill(flat, color: img.ColorRgb8(0x07, 0x0D, 0x22));
  img.compositeImage(flat, source);
  File(args[1]).writeAsBytesSync(img.encodePng(flat));
}
