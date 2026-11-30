import 'package:dio/dio.dart' show FormData, MultipartFile;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/task_progress.dart';
import 'import_file.dart';
import 'request_progress.dart';

/// Your imports, newest first (FR-BACK-06).
final importsProvider = FutureProvider.autoDispose<List<ImportSummary>>(
  (ref) async =>
      (await ref.watch(apiProvider).imports.getImports()).imports ??
      const <ImportSummary>[],
  retry: (_, _) => null,
);

/// Bulk back-load: choose a CSV, XLSX or text file, then map it, run it and
/// review the draft (FR-BACK-06). Earlier imports are listed below.
class ImportsScreen extends ConsumerStatefulWidget {
  const ImportsScreen({super.key});

  @override
  ConsumerState<ImportsScreen> createState() => _ImportsScreenState();
}

class _ImportsScreenState extends ConsumerState<ImportsScreen> {
  static final _created = DateFormat('d MMM');

  bool _busy = false;
  String? _error;

  /// While a file goes up and is read: the server's side of it.
  RequestFollower? _follower;

  /// How much of the file has gone, as (sent, total) bytes.
  (int, int)? _sent;

  @override
  void dispose() {
    _follower?.stop();
    super.dispose();
  }

  Future<void> _choose() async {
    final l10n = AppLocalizations.of(context);
    setState(() => _error = null);
    final ImportFile? file;
    try {
      file = await ref.read(chooseImportFileProvider)();
    } on Exception {
      setState(() => _error = l10n.importChooseFailed);
      return;
    }
    if (file == null || !mounted) return;
    final size = file.bytes.length;
    if (size > maxImportBytes) {
      setState(() => _error = l10n.importTooLarge);
      return;
    }
    final follower = RequestFollower(
      ref.read(apiProvider).progress,
      onChange: () {
        if (mounted) setState(() {});
      },
    )..start();
    setState(() {
      _busy = true;
      _follower = follower;
      _sent = (0, size);
    });
    try {
      // Straight through Dio, as the generated client can't report the bytes
      // sent.
      final response = await ref
          .read(dioProvider)
          .post<Map<String, Object?>>(
            '/api/v1/imports',
            queryParameters: {'progress': follower.token},
            data: FormData.fromMap({
              'file': MultipartFile.fromBytes(file.bytes, filename: file.name),
            }),
            options: securedOptions.copyWith(
              contentType: 'multipart/form-data',
            ),
            onSendProgress: (sent, total) {
              if (mounted) setState(() => _sent = (sent, total));
            },
          );
      final view = ImportView.fromJson(response.data!);
      follower.stop();
      if (!mounted) return;
      setState(() {
        _busy = false;
        _follower = null;
      });
      await context.push(AppRoutes.logImport(view.id!));
      ref.invalidate(importsProvider);
    } on Exception catch (error) {
      follower.stop();
      if (!mounted) return;
      setState(() {
        _busy = false;
        _follower = null;
        _error = ApiProblem.from(error).message(l10n);
      });
    }
  }

  /// Sending the file is the first step, then the server's
  /// (`ImportService.UPLOAD_STEPS`).
  TaskStatus _uploadStatus(AppLocalizations l10n, RequestFollower follower) {
    const serverSteps = 3;
    final (sent, total) = _sent ?? (0, 0);
    if (follower.latest == null && (total == 0 || sent < total)) {
      return TaskStatus(
        label: l10n.progressSendingFile,
        detail: total == 0
            ? null
            : l10n.progressSentOf(_size(sent), _size(total)),
        fraction: total == 0 ? 0 : sent / total / (serverSteps + 1),
        step: 1,
        steps: serverSteps + 1,
        elapsed: follower.elapsed,
      );
    }
    return requestStatus(
      l10n,
      follower.latest,
      waiting: l10n.progressReadingFile,
      serverSteps: serverSteps,
      before: 1,
      elapsed: follower.elapsed,
    );
  }

  static String _size(int bytes) => bytes < 1024 * 1024
      ? '${(bytes / 1024).ceil()} KB'
      : '${(bytes / (1024 * 1024)).toStringAsFixed(1)} MB';

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final imports = ref.watch(importsProvider);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.importsTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            Text(l10n.importsIntro, style: muted),
            const SizedBox(height: TokenSpace.s16),
            GradientButton(
              label: l10n.importsChoose,
              busy: _busy,
              onPressed: _choose,
            ),
            if (_follower case final follower? when _busy) ...[
              const SizedBox(height: TokenSpace.s16),
              GlassCard(
                child: TaskProgress(status: _uploadStatus(l10n, follower)),
              ),
              const SizedBox(height: TokenSpace.s8),
              Text(l10n.progressKeepOpen, style: muted),
            ],
            if (_error case final error?) ...[
              const SizedBox(height: TokenSpace.s12),
              ErrorMessage(error),
            ],
            const SizedBox(height: TokenSpace.s24),
            ...switch (imports) {
              AsyncData(:final value) when value.isEmpty => const <Widget>[],
              AsyncData(:final value) => [
                SectionLabel(l10n.importsEarlier),
                const SizedBox(height: TokenSpace.s8),
                GlassCard(
                  padding: EdgeInsets.zero,
                  child: Column(
                    children: [
                      for (final (index, job) in value.indexed) ...[
                        if (index > 0) const Divider(height: 1),
                        ListTile(
                          leading: Icon(_icon(job.kind)),
                          title: Text(job.fileName ?? ''),
                          subtitle: Text(
                            [
                              importStatusLabel(l10n, job.status?.value),
                              if (job.createdAt case final created?)
                                _created.format(created.toLocal()),
                            ].join(' · '),
                            style: TokenText.caption.copyWith(
                              color: TokenColors.textMuted,
                            ),
                          ),
                          trailing: const Icon(LucideIcons.chevronRight),
                          onTap: () async {
                            await context.push(AppRoutes.logImport(job.id!));
                            ref.invalidate(importsProvider);
                          },
                        ),
                      ],
                    ],
                  ),
                ),
              ],
              AsyncError(:final error) when !imports.isLoading => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: TextButton(
                    onPressed: () => ref.invalidate(importsProvider),
                    child: Text(l10n.tryAgain),
                  ),
                ),
              ],
              _ => [const Center(child: CircularProgressIndicator())],
            },
          ],
        ),
      ),
    );
  }

  static IconData _icon(ImportSummaryKind? kind) => switch (kind) {
    ImportSummaryKind.text => LucideIcons.fileText,
    _ => LucideIcons.fileSpreadsheet,
  };
}

/// Where an import is up to, in a few words, from its status's JSON name.
String importStatusLabel(AppLocalizations l10n, String? status) =>
    switch (status) {
      'NEEDS_MAPPING' => l10n.importStatusNeedsMapping,
      'MAPPED' => l10n.importStatusMapped,
      'QUEUED' => l10n.importStatusQueued,
      'RUNNING' => l10n.importStatusRunning,
      'READY' => l10n.importStatusReady,
      'FAILED' => l10n.importStatusFailed,
      _ => '',
    };
