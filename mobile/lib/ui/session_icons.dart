import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

/// The curated icons a session category or type can show (SPEC FR-TRN-39),
/// by the key the server keeps. A picker offers these; a key the app doesn't
/// know shows a neutral icon, so nothing breaks when one is added.
const Map<String, IconData> sessionIcons = {
  'activity': LucideIcons.activity,
  'bed': LucideIcons.bed,
  'bike': LucideIcons.bike,
  'book-open': LucideIcons.bookOpen,
  'brain': LucideIcons.brain,
  'code': LucideIcons.code,
  'drum': LucideIcons.drum,
  'dumbbell': LucideIcons.dumbbell,
  'eye': LucideIcons.eye,
  'flame': LucideIcons.flame,
  'flower-2': LucideIcons.flower2,
  'footprints': LucideIcons.footprints,
  'gamepad-2': LucideIcons.gamepad2,
  'glasses': LucideIcons.glasses,
  'graduation-cap': LucideIcons.graduationCap,
  'guitar': LucideIcons.guitar,
  'hand': LucideIcons.hand,
  'heart-pulse': LucideIcons.heartPulse,
  'languages': LucideIcons.languages,
  'leaf': LucideIcons.leaf,
  'mic-vocal': LucideIcons.micVocal,
  'moon': LucideIcons.moon,
  'mountain': LucideIcons.mountain,
  'music': LucideIcons.music,
  'palette': LucideIcons.palette,
  'pencil': LucideIcons.pencil,
  'person-standing': LucideIcons.personStanding,
  'piano': LucideIcons.piano,
  'pill': LucideIcons.pill,
  'smile': LucideIcons.smile,
  'sparkles': LucideIcons.sparkles,
  'star': LucideIcons.star,
  'stethoscope': LucideIcons.stethoscope,
  'sun': LucideIcons.sun,
  'target': LucideIcons.target,
  'timer': LucideIcons.timer,
  'trophy': LucideIcons.trophy,
  'users': LucideIcons.users,
  'wallet': LucideIcons.wallet,
  'waves': LucideIcons.waves,
};

/// The icon for [key], or a neutral one for a key the app doesn't know.
IconData sessionIcon(String? key) => sessionIcons[key] ?? LucideIcons.circleDot;
