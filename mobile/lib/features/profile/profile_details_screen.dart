import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/form_page.dart';
import '../../ui/gradient_button.dart';
import '../../ui/section_label.dart';
import 'height.dart';
import '../settings/structure/setting_anchor.dart';
import '../setup/setup_step.dart';
import 'profile_setup.dart';

// The generated client has one enum per request and response; the form holds
// the request's.
typedef _Units = UpdateProfileRequestUnits;
typedef _GymUnit = UpdateProfileRequestGymWeightUnit;
typedef _BodyUnit = UpdateProfileRequestBodyWeightUnit;
typedef _Sex = UpdateProfileRequestSex;

/// The Quick profile (FR-ACC-04): the name the coach uses, units, date of
/// birth, sex and height. The engine uses these for its starting estimates.
///
/// It's shown twice: as step 5 of onboarding ([onboarding], SPEC §7.4), where
/// it can be skipped, and from Profile to change the details later. Nothing
/// is required, and only what's filled in is sent.
class ProfileDetailsScreen extends ConsumerWidget {
  const ProfileDetailsScreen({super.key, required this.onboarding});

  final bool onboarding;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final profile = ref.watch(profileProvider);

    return FormPage(
      title: onboarding ? l10n.profileSetupTitle : l10n.profileYourDetails,
      intro: l10n.profileDetailsIntro,
      leading: onboarding
          ? null
          : Align(
              alignment: Alignment.centerLeft,
              child: IconButton(
                icon: const Icon(LucideIcons.chevronLeft),
                tooltip: MaterialLocalizations.of(context).backButtonTooltip,
                onPressed: context.pop,
              ),
            ),
      children: switch (profile) {
        AsyncData(:final value) => [
          _ProfileForm(profile: value, onboarding: onboarding),
        ],
        AsyncError(:final error) => [
          ErrorMessage(ApiProblem.from(error).message(l10n)),
          const SizedBox(height: TokenSpace.s16),
          TextButton(
            onPressed: () => ref.invalidate(profileProvider),
            child: Text(l10n.tryAgain),
          ),
          if (onboarding) const _SkipButton(),
        ],
        _ => [const Center(child: CircularProgressIndicator())],
      },
    );
  }
}

class _ProfileForm extends ConsumerStatefulWidget {
  const _ProfileForm({required this.profile, required this.onboarding});

  final ProfileResponse profile;
  final bool onboarding;

  @override
  ConsumerState<_ProfileForm> createState() => _ProfileFormState();
}

class _ProfileFormState extends ConsumerState<_ProfileForm> {
  static final _apiDate = DateFormat('yyyy-MM-dd');
  static final _shownDate = DateFormat('d MMM yyyy');
  static final _shownCm = NumberFormat('0.#');

  final _name = TextEditingController();
  final _dobText = TextEditingController();
  final _cm = TextEditingController();
  final _feet = TextEditingController();
  final _inches = TextEditingController();

  late _Units _units;

  /// Gym weights in kg or lb (FR-TRN-49): an exercise can have its own.
  late _GymUnit _gymUnit;
  late final _GymUnit _savedGymUnit;

  /// Body weight in kg or lb (FR-MEAS-02): weigh-ins, the trend and goals.
  late _BodyUnit _bodyUnit;
  late final _BodyUnit _savedBodyUnit;
  DateTime? _dob;
  _Sex? _sex;

  /// The height in centimetres, whichever units it was typed in. Null when
  /// the fields are empty or don't hold a number.
  num? _heightCm;

  bool _heightInvalid = false;
  bool _busy = false;
  ApiProblem? _problem;

  bool get _metric => _units == _Units.metric;

  /// Whether the saved profile is in imperial units.
  late final bool _imperialOffered;

  @override
  void initState() {
    super.initState();
    final profile = widget.profile;
    _name.text = profile.preferredName ?? '';
    _units = profile.units == ProfileResponseUnits.imperial
        ? _Units.imperial
        : _Units.metric;
    _imperialOffered = _units == _Units.imperial;
    _gymUnit = _savedGymUnit =
        profile.gymWeightUnit == ProfileResponseGymWeightUnit.lb
        ? _GymUnit.lb
        : _GymUnit.kg;
    _bodyUnit = _savedBodyUnit =
        profile.bodyWeightUnit == ProfileResponseBodyWeightUnit.lb
        ? _BodyUnit.lb
        : _BodyUnit.kg;
    _sex = switch (profile.sex) {
      ProfileResponseSex.female => _Sex.female,
      ProfileResponseSex.male => _Sex.male,
      null => null,
    };
    if (profile.dob case final dob?) _setDob(DateTime.parse(dob));
    _heightCm = profile.heightCm;
    _showHeight();
  }

  @override
  void dispose() {
    for (final controller in [_name, _dobText, _cm, _feet, _inches]) {
      controller.dispose();
    }
    super.dispose();
  }

  void _setDob(DateTime dob) {
    _dob = dob;
    _dobText.text = _shownDate.format(dob);
  }

  Future<void> _pickDob() async {
    final today = DateUtils.dateOnly(ref.read(clockProvider)());
    final picked = await showDatePicker(
      context: context,
      helpText: AppLocalizations.of(context).profileDateOfBirth,
      // Opens on the years: nobody wants to page back month by month.
      initialDatePickerMode: DatePickerMode.year,
      initialDate: _dob ?? DateTime(today.year - 30, today.month, today.day),
      firstDate: DateTime(today.year - 120),
      // The API wants a date in the past.
      lastDate: today.subtract(const Duration(days: 1)),
    );
    if (picked != null) setState(() => _setDob(picked));
  }

  /// Writes [_heightCm] into the fields for both units.
  void _showHeight() {
    final cm = _heightCm;
    final imperial = cm == null ? null : Height.toFeetAndInches(cm);
    _cm.text = cm == null ? '' : _shownCm.format(cm);
    _feet.text = imperial == null ? '' : '${imperial.feet}';
    _inches.text = imperial == null ? '' : '${imperial.inches}';
  }

  bool get _heightEmpty =>
      _metric ? _cm.text.isEmpty : _feet.text.isEmpty && _inches.text.isEmpty;

  /// Reads [_heightCm] back from the fields for the units in use.
  void _heightChanged() {
    if (_heightEmpty) {
      _heightCm = null;
    } else if (_metric) {
      final cm = double.tryParse(_cm.text);
      _heightCm = cm == null ? null : Height.round(cm);
    } else {
      _heightCm = Height.fromFeetAndInches(
        feet: int.tryParse(_feet.text) ?? 0,
        inches: int.tryParse(_inches.text) ?? 0,
      );
    }
    if (_heightInvalid) setState(() => _heightInvalid = false);
  }

  void _unitsChanged(_Units units) {
    setState(() {
      _units = units;
      // The same height, shown in the new units.
      _showHeight();
      _heightInvalid = false;
    });
  }

  Future<void> _submit() async {
    final height = _heightCm;
    final heightInvalid =
        !_heightEmpty && (height == null || !Height.inRange(height));
    setState(() {
      _heightInvalid = heightInvalid;
      _problem = null;
    });
    if (heightInvalid) return;

    setState(() => _busy = true);
    try {
      final name = _name.text.trim();
      await ref
          .read(apiProvider)
          .me
          .patchMe(
            body: UpdateProfileRequest(
              preferredName: name.isEmpty ? null : name,
              units: _units,
              // Sent only when changed, so a new unit is a choice.
              gymWeightUnit: _gymUnit == _savedGymUnit ? null : _gymUnit,
              bodyWeightUnit: _bodyUnit == _savedBodyUnit ? null : _bodyUnit,
              dob: _dob == null ? null : _apiDate.format(_dob!),
              sex: _sex,
              heightCm: height,
            ),
          );
      // Screens that show weights follow the new default.
      ref.invalidate(profileProvider);
      if (widget.onboarding) {
        // The router moves on to connecting devices when this becomes true.
        await ref.read(setupStepProvider.notifier).start();
        await ref.read(profileSetupDoneProvider.notifier).markDone();
      } else if (mounted) {
        context.pop();
      }
    } on Object catch (error) {
      if (mounted) setState(() => _problem = ApiProblem.from(error));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const gap = SizedBox(height: TokenSpace.s20);
    const labelGap = SizedBox(height: TokenSpace.s8);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        SettingAnchor(
          id: 'details.name',
          child: TextField(
            controller: _name,
            decoration: InputDecoration(
              labelText: l10n.fieldPreferredName,
              errorText: _problem?.fieldErrors['preferredName'],
              counterText: '',
            ),
            maxLength: 50,
            textCapitalization: TextCapitalization.words,
            autofillHints: const [AutofillHints.givenName],
          ),
        ),
        // Imperial only changes the height field so far, so the choice is
        // offered only to someone who already has it, to switch back
        // (app review, recommendation 8).
        if (_imperialOffered) ...[
          gap,
          SectionLabel(l10n.profileUnits),
          labelGap,
          SegmentedButton<_Units>(
            showSelectedIcon: false,
            segments: [
              ButtonSegment(
                value: _Units.metric,
                label: Text(l10n.profileUnitsMetric),
              ),
              ButtonSegment(
                value: _Units.imperial,
                label: Text(l10n.profileUnitsImperial),
              ),
            ],
            selected: {_units},
            onSelectionChanged: (selected) => _unitsChanged(selected.single),
          ),
        ],
        gap,
        SettingAnchor(
          id: 'details.gymWeight',
          child: SectionLabel(l10n.profileGymWeights),
        ),
        labelGap,
        SegmentedButton<_GymUnit>(
          key: const ValueKey('gymWeightUnit'),
          showSelectedIcon: false,
          segments: [
            ButtonSegment(value: _GymUnit.kg, label: Text(l10n.trainKg)),
            ButtonSegment(value: _GymUnit.lb, label: Text(l10n.trainLb)),
          ],
          selected: {_gymUnit},
          onSelectionChanged: (selected) =>
              setState(() => _gymUnit = selected.single),
        ),
        const SizedBox(height: TokenSpace.s4),
        Text(
          l10n.profileGymWeightsHint,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        gap,
        SettingAnchor(
          id: 'details.bodyWeight',
          child: SectionLabel(l10n.profileBodyWeight),
        ),
        labelGap,
        SegmentedButton<_BodyUnit>(
          key: const ValueKey('bodyWeightUnit'),
          showSelectedIcon: false,
          segments: [
            ButtonSegment(value: _BodyUnit.kg, label: Text(l10n.trainKg)),
            ButtonSegment(value: _BodyUnit.lb, label: Text(l10n.trainLb)),
          ],
          selected: {_bodyUnit},
          onSelectionChanged: (selected) =>
              setState(() => _bodyUnit = selected.single),
        ),
        const SizedBox(height: TokenSpace.s4),
        Text(
          l10n.profileBodyWeightHint,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        gap,
        SettingAnchor(
          id: 'details.dob',
          child: TextField(
            controller: _dobText,
            readOnly: true,
            onTap: _pickDob,
            decoration: InputDecoration(
              labelText: l10n.profileDateOfBirth,
              errorText: _problem?.fieldErrors['dob'],
              suffixIcon: const Icon(LucideIcons.calendar),
            ),
          ),
        ),
        gap,
        SettingAnchor(id: 'details.sex', child: SectionLabel(l10n.profileSex)),
        labelGap,
        SegmentedButton<_Sex>(
          showSelectedIcon: false,
          emptySelectionAllowed: true,
          segments: [
            ButtonSegment(
              value: _Sex.female,
              label: Text(l10n.profileSexFemale),
            ),
            ButtonSegment(value: _Sex.male, label: Text(l10n.profileSexMale)),
          ],
          selected: {?_sex},
          onSelectionChanged: (selected) =>
              setState(() => _sex = selected.firstOrNull),
        ),
        labelGap,
        Text(
          l10n.profileSexHelp,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        gap,
        if (_metric)
          SettingAnchor(
            id: 'details.height',
            child: _heightField(_cm, l10n.profileHeightCm, decimal: true),
          )
        else ...[
          SettingAnchor(
            id: 'details.height',
            child: SectionLabel(l10n.profileHeight),
          ),
          labelGap,
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(child: _heightField(_feet, l10n.profileHeightFeet)),
              const SizedBox(width: TokenSpace.s12),
              Expanded(child: _heightField(_inches, l10n.profileHeightInches)),
            ],
          ),
        ],
        if (_heightInvalid || _problem?.fieldErrors['heightCm'] != null) ...[
          labelGap,
          ErrorMessage(
            _problem?.fieldErrors['heightCm'] ??
                (_metric
                    ? l10n.profileHeightRangeMetric
                    : l10n.profileHeightRangeImperial),
          ),
        ],
        if (_problem case final problem?) ...[
          gap,
          ErrorMessage(problem.message(l10n)),
        ],
        const SizedBox(height: TokenSpace.s24),
        GradientButton(
          label: widget.onboarding
              ? l10n.profileSaveAndContinue
              : l10n.profileSave,
          busy: _busy,
          onPressed: _submit,
        ),
        if (widget.onboarding) ...[
          const SizedBox(height: TokenSpace.s8),
          const _SkipButton(),
        ],
      ],
    );
  }

  Widget _heightField(
    TextEditingController controller,
    String label, {
    bool decimal = false,
  }) => TextField(
    controller: controller,
    onChanged: (_) => _heightChanged(),
    decoration: InputDecoration(labelText: label),
    keyboardType: TextInputType.numberWithOptions(decimal: decimal),
    inputFormatters: [
      // Up to three digits, and for centimetres one decimal place.
      FilteringTextInputFormatter.allow(
        RegExp(decimal ? r'^\d{0,3}(\.\d?)?' : r'^\d{0,3}'),
      ),
    ],
  );
}

/// Leaves the Quick profile for later. The engine uses its defaults meanwhile.
class _SkipButton extends ConsumerWidget {
  const _SkipButton();

  @override
  Widget build(BuildContext context, WidgetRef ref) => TextButton(
    onPressed: () async {
      await ref.read(setupStepProvider.notifier).start();
      await ref.read(profileSetupDoneProvider.notifier).markDone();
    },
    child: Text(AppLocalizations.of(context).profileSkip),
  );
}
