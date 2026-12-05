import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';

import '../../api/generated/relentless_api.dart';
import 'problem_text.dart';

/// What went wrong (SPEC FR-ADM-15).
enum ProblemKind {
  /// Code that failed, or a screen that couldn't be drawn.
  crash,

  /// An API request that failed.
  request,

  /// An error shown to the person.
  shown,

  /// A log that didn't go through or got no reply.
  logFailed,

  /// A log that had to go again: queued to retry, or Try again pressed.
  logRetry,

  /// A progress bar or banner still showing after two minutes.
  stuck,
}

/// Reports every problem the app meets to the server, so the owner sees a
/// failure without waiting to be told (SPEC FR-ADM-15, D64).
///
/// Reports are stripped of health data ([ProblemText]), the same problem is
/// counted rather than repeated, and they go in batches every
/// [ProblemReporter.every]. Reporting never throws, never slows what the
/// person is doing, and at most [maxWaiting] problems wait to be sent.
class ProblemReporter {
  ProblemReporter({
    required this.send,
    required this.screen,
    required this.canSend,
    this.build = '',
    this.every = const Duration(seconds: 30),
  }) {
    _timer = Timer.periodic(every, (_) => unawaited(flush()));
  }

  /// The one reporter for the app, set while one is running, so code with no
  /// Riverpod `ref` (an uncaught error, a widget) can report.
  static ProblemReporter? current;

  /// Reports through [current], if there is one.
  static void report(
    ProblemKind kind, {
    Object? error,
    StackTrace? stack,
    String? message,
    String? method,
    String? route,
    int? status,
  }) => current?.add(
    kind,
    error: error,
    stack: stack,
    message: message,
    method: method,
    route: route,
    status: status,
  );

  /// Reports an error nothing caught, as a crash. A failed API request is
  /// left out: the request interceptor already decided whether it's a problem
  /// (and reported it, or skipped it as expected), so a screen that lets it
  /// go uncaught, say when the connection drops, isn't a second, louder
  /// report of the same failure.
  static void reportUncaught(Object error, StackTrace? stack) {
    if (error is DioException) return;
    report(ProblemKind.crash, error: error, stack: stack);
  }

  static const maxWaiting = 50;

  final Future<void> Function(ProblemReportRequest request) send;

  /// The route of the screen showing now.
  final String Function() screen;

  /// Whether the server can be told now: signed in, and not a demo of the
  /// tests' fake backend.
  final bool Function() canSend;
  final String build;
  final Duration every;

  late final Timer _timer;
  final _waiting = <String, ProblemReportItem>{};
  bool _sending = false;

  /// The problems waiting to be sent.
  @visibleForTesting
  List<ProblemReportItem> get waiting => List.unmodifiable(_waiting.values);

  void add(
    ProblemKind kind, {
    Object? error,
    StackTrace? stack,
    String? message,
    String? method,
    String? route,
    int? status,
  }) {
    try {
      final text = [
        if (error != null) error.runtimeType.toString(),
        message ?? (error == null ? null : _message(error)),
      ].whereType<String>().where((part) => part.isNotEmpty).join(': ');
      final item = ProblemReportItem(
        kind: _kinds[kind]!,
        screen: ProblemText.route(_safeScreen()),
        method: method,
        route: ProblemText.route(route),
        status: status,
        message: ProblemText.detail(text),
        stack: ProblemText.stack(stack?.toString()),
        count: 1,
      );
      final key = [
        item.kind.value,
        item.screen,
        item.method,
        item.route,
        item.status,
        item.message,
        item.stack?.split('\n').first,
      ].join('|');
      final had = _waiting[key];
      if (had != null) {
        _waiting[key] = ProblemReportItem(
          kind: had.kind,
          screen: had.screen,
          method: had.method,
          route: had.route,
          status: had.status,
          message: had.message,
          stack: had.stack,
          count: ((had.count ?? 1) + 1).clamp(1, 1000),
        );
      } else if (_waiting.length < maxWaiting) {
        _waiting[key] = item;
      }
    } on Object {
      // Reporting never makes things worse.
    }
  }

  /// Sends what's waiting, if the server can be told now. What can't be sent
  /// waits for the next try.
  Future<void> flush() async {
    if (_sending || _waiting.isEmpty || !canSend()) return;
    _sending = true;
    final batch = Map.of(_waiting);
    _waiting.clear();
    try {
      await send(
        ProblemReportRequest(
          build: build.isEmpty ? null : build,
          problems: batch.values.toList(),
        ),
      );
    } on Object {
      for (final entry in batch.entries) {
        if (_waiting.length >= maxWaiting) break;
        _waiting.putIfAbsent(entry.key, () => entry.value);
      }
    } finally {
      _sending = false;
    }
  }

  void dispose() {
    _timer.cancel();
    if (identical(current, this)) current = null;
  }

  String _safeScreen() {
    try {
      return screen();
    } on Object {
      return '';
    }
  }

  static String _message(Object error) {
    try {
      final text = error.toString();
      final type = error.runtimeType.toString();
      return text.startsWith(type) ? text.substring(type.length) : text;
    } on Object {
      return '';
    }
  }

  static const _kinds = {
    ProblemKind.crash: ProblemReportItemKind.crash,
    ProblemKind.request: ProblemReportItemKind.request,
    ProblemKind.shown: ProblemReportItemKind.shown,
    ProblemKind.logFailed: ProblemReportItemKind.logFailed,
    ProblemKind.logRetry: ProblemReportItemKind.logRetry,
    ProblemKind.stuck: ProblemReportItemKind.stuck,
  };
}
