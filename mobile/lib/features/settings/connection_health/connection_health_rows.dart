part of 'connection_health_screen.dart';

// Connection health: the rows on the screen, one builder per service, from the
// server's report and the phone's own checks.

/// Every row, by section, in plain English (FR-SET-05). Model names and
/// timings show only with [advanced] tools on (app review, recommendation 6).
List<(String, List<HealthLine>)> healthSections(
  AppLocalizations l10n,
  HealthReport report, {
  required DateTime now,
  bool advanced = true,
  bool deviceData = true,
  bool appleHealth = false,
}) {
  final offline = report.server.reach == Reach.offline;
  final missing = report.detailsMissing;

  /// A row for a service behind the server, or why it wasn't checked.
  HealthLine server(
    ServiceHealthKey key,
    IconData icon,
    String name,
    HealthLine Function(ServiceHealth s) describe,
  ) {
    final found = report.services[key];
    if (found != null) return describe(found);
    return HealthLine(
      icon: icon,
      name: name,
      status: offline || missing == DetailsMissing.offline
          ? HealthStatus.offline
          : HealthStatus.unknown,
      meaning: offline || missing == DetailsMissing.offline
          ? l10n.healthBackOnline
          : l10n.healthNoAnswer,
    );
  }

  final dbDown =
      report.services[ServiceHealthKey.database]?.state ==
      ServiceHealthState.down;

  final sections = [
    (
      l10n.healthSectionPhone,
      [_connection(l10n, report.server), _signIn(l10n, report)],
    ),
    (
      l10n.healthSectionServer,
      [
        server(
          ServiceHealthKey.database,
          LucideIcons.database,
          l10n.healthDatabase,
          (s) => _database(l10n, s, advanced: advanced),
        ),
        server(
          ServiceHealthKey.encryption,
          LucideIcons.lockKeyhole,
          l10n.healthEncryption,
          (s) => _encryption(l10n, s),
        ),
        server(
          ServiceHealthKey.aiService,
          LucideIcons.sparkles,
          l10n.healthAiService,
          (s) => _aiService(l10n, s, dbDown: dbDown),
        ),
      ],
    ),
    (l10n.healthSectionAi, _aiRows(l10n, report, server, advanced: advanced)),
    (
      l10n.healthSectionDevice,
      _deviceRows(
        l10n,
        report,
        now,
        server,
        deviceData: deviceData,
        appleHealth: appleHealth,
        offline: offline,
      ),
    ),
  ];
  // A section left with no rows isn't shown.
  return [
    for (final section in sections)
      if (section.$2.isNotEmpty) section,
  ];
}

/// A row for a service behind the server, or why it wasn't checked.
typedef _ServerRow = HealthLine Function(
  ServiceHealthKey key,
  IconData icon,
  String name,
  HealthLine Function(ServiceHealth s) describe,
);

/// The AI helpers, the AI budget and your own AI when one is connected.
List<HealthLine> _aiRows(
  AppLocalizations l10n,
  HealthReport report,
  _ServerRow server, {
  required bool advanced,
}) => [
  for (final (key, icon, name, role) in [
    (
      ServiceHealthKey.coach,
      LucideIcons.sparkle,
      l10n.healthCoach,
      l10n.healthCoachRole,
    ),
    (
      ServiceHealthKey.nutritionist,
      LucideIcons.apple,
      l10n.healthNutritionist,
      l10n.healthNutritionistRole,
    ),
    (
      ServiceHealthKey.logAssistant,
      LucideIcons.messageCircle,
      l10n.healthLogAssistant,
      l10n.healthLogAssistantRole,
    ),
  ])
    server(
      key,
      icon,
      name,
      (s) => _helper(l10n, s, icon, name, role, advanced: advanced),
    ),
  server(
    ServiceHealthKey.aiBudget,
    LucideIcons.wallet,
    l10n.healthAiBudget,
    (s) => _budget(l10n, s),
  ),
  // Only when one is connected (FR-OWN-05).
  if (report.services[ServiceHealthKey.ownAi] case final own?)
    _ownAi(l10n, own),
];

/// This phone's health data, its sync and what's waiting on it.
List<HealthLine> _deviceRows(
  AppLocalizations l10n,
  HealthReport report,
  DateTime now,
  _ServerRow server, {
  required bool deviceData,
  required bool appleHealth,
  required bool offline,
}) => [
  // Only on a phone with a health hub (an iPhone has none yet).
  if (deviceData) ...[
    if (appleHealth)
      _appleHealth(l10n, report.healthConnect)
    else
      _healthConnect(l10n, report.healthConnect),
    _backgroundSync(l10n, report, now, server, appleHealth: appleHealth),
  ],
  if (report.waitingOnPhone case final count?)
    _waiting(l10n, count, offline: offline),
];

HealthLine _connection(AppLocalizations l10n, ServerReach server) {
  const icon = LucideIcons.wifi;
  final name = l10n.healthConnection;
  return switch (server.reach) {
    Reach.offline => HealthLine(
      icon: LucideIcons.cloudOff,
      name: name,
      status: HealthStatus.offline,
      meaning: l10n.healthConnectionOffline,
      todo: l10n.healthConnectionOfflineTodo,
    ),
    Reach.serverTrouble => HealthLine(
      icon: icon,
      name: name,
      status: HealthStatus.down,
      meaning: l10n.healthConnectionTrouble,
      todo: l10n.healthConnectionTroubleTodo,
    ),
    Reach.reached when server.medianMs! > slowPingMs => HealthLine(
      icon: icon,
      name: name,
      status: HealthStatus.slow,
      meaning: l10n.healthConnectionSlow(server.medianMs!),
      todo: l10n.healthConnectionSlowTodo,
    ),
    Reach.reached => HealthLine(
      icon: icon,
      name: name,
      status: HealthStatus.working,
      meaning: server.wokeUp
          ? l10n.healthConnectionWokeUp(
              server.medianMs!,
              (server.firstMs! / 1000).toStringAsFixed(1),
            )
          : l10n.healthConnectionOk(server.medianMs!),
    ),
  };
}

/// A typical round trip slower than this is slow.
const slowPingMs = 1000;

HealthLine _signIn(AppLocalizations l10n, HealthReport report) {
  const icon = LucideIcons.keyRound;
  final name = l10n.healthSignIn;
  return switch (report.detailsMissing) {
    null => HealthLine(
      icon: icon,
      name: name,
      status: HealthStatus.working,
      meaning: l10n.healthSignInOk,
    ),
    DetailsMissing.signedOut => HealthLine(
      icon: icon,
      name: name,
      status: HealthStatus.down,
      meaning: l10n.healthSignInOut,
      todo: l10n.healthSignInOutTodo,
      action: HealthAction.signIn,
    ),
    DetailsMissing.offline => HealthLine(
      icon: icon,
      name: name,
      status: HealthStatus.offline,
      meaning: l10n.healthBackOnline,
    ),
    DetailsMissing.noAnswer => HealthLine(
      icon: icon,
      name: name,
      status: HealthStatus.unknown,
      meaning: l10n.healthNoAnswer,
    ),
  };
}

HealthStatus _status(ServiceHealthState? state) => switch (state) {
  ServiceHealthState.ok => HealthStatus.working,
  ServiceHealthState.slow => HealthStatus.slow,
  ServiceHealthState.attention => HealthStatus.attention,
  ServiceHealthState.down => HealthStatus.down,
  ServiceHealthState.off => HealthStatus.off,
  null => HealthStatus.unknown,
};

HealthLine _database(
  AppLocalizations l10n,
  ServiceHealth s, {
  required bool advanced,
}) {
  final status = _status(s.state);
  final ms = s.latencyMs ?? 0;
  return HealthLine(
    icon: LucideIcons.database,
    name: l10n.healthDatabase,
    status: status,
    meaning: switch (status) {
      HealthStatus.working when !advanced => l10n.healthDatabaseOkPlain,
      HealthStatus.working => l10n.healthDatabaseOk(ms),
      HealthStatus.slow when !advanced => l10n.healthDatabaseSlowPlain,
      HealthStatus.slow => l10n.healthDatabaseSlow(ms),
      _ => l10n.healthDatabaseDown,
    },
    todo: status == HealthStatus.down ? l10n.healthTryLater : null,
  );
}

HealthLine _encryption(AppLocalizations l10n, ServiceHealth s) {
  final status = _status(s.state);
  final ms = s.latencyMs ?? 0;
  final missing = s.reason == ServiceHealthReason.notConfigured;
  return HealthLine(
    icon: LucideIcons.lockKeyhole,
    name: l10n.healthEncryption,
    status: status,
    meaning: switch (status) {
      HealthStatus.working => l10n.healthEncryptionOk(ms),
      HealthStatus.slow => l10n.healthEncryptionSlow(ms),
      _ when missing => l10n.healthEncryptionMissing,
      _ => l10n.healthEncryptionDown,
    },
    todo: status == HealthStatus.down
        ? (missing ? l10n.healthServerSetup : l10n.healthTryLater)
        : null,
  );
}

HealthLine _aiService(
  AppLocalizations l10n,
  ServiceHealth s, {
  required bool dbDown,
}) {
  final status = _status(s.state);
  final ms = s.latencyMs ?? 0;
  final (meaning, todo) = switch ((status, s.reason)) {
    (HealthStatus.working, _) => (l10n.healthAiServiceOk(ms), null),
    (HealthStatus.slow, _) => (l10n.healthAiServiceSlow(ms), null),
    (_, ServiceHealthReason.notConfigured) => (
      l10n.healthAiServiceMissing,
      l10n.healthServerSetup,
    ),
    (_, ServiceHealthReason.keyRejected) => (
      l10n.healthAiServiceKeyRejected,
      l10n.healthAiServiceKeyRejectedTodo,
    ),
    (_, ServiceHealthReason.busy) => (
      l10n.healthAiServiceBusy,
      l10n.healthTryLater,
    ),
    (_, ServiceHealthReason.unreachable) => (
      l10n.healthAiServiceUnreachable,
      l10n.healthTryLater,
    ),
    (_, ServiceHealthReason.databaseDown) => (l10n.healthDatabaseNeeded, null),
    _ => (l10n.healthAiServiceFailed, l10n.healthTryLater),
  };
  return HealthLine(
    icon: LucideIcons.sparkles,
    name: l10n.healthAiService,
    status: s.reason == ServiceHealthReason.databaseDown && dbDown
        ? HealthStatus.unknown
        : status,
    meaning: meaning,
    todo: todo,
  );
}

HealthLine _helper(
  AppLocalizations l10n,
  ServiceHealth s,
  IconData icon,
  String name,
  String role, {
  required bool advanced,
}) {
  final status = _status(s.state);
  final model = s.model ?? '';
  final ms = s.latencyMs ?? 0;
  final resets = s.resetsOn;
  final (meaning, todo, action) = switch ((status, s.reason)) {
    (HealthStatus.working, _) when !advanced => (role, null, null),
    (HealthStatus.working, _) => (
      l10n.healthHelperOk(role, model, ms),
      null,
      null,
    ),
    (HealthStatus.slow, _) when !advanced => (
      l10n.healthHelperSlowPlain(role),
      null,
      null,
    ),
    (HealthStatus.slow, _) => (l10n.healthHelperSlow(role, model), null, null),
    (_, ServiceHealthReason.taskOff) => (
      l10n.healthHelperOff(role),
      null,
      null,
    ),
    (_, ServiceHealthReason.consentWithdrawn) => (
      l10n.healthHelperNoConsent(role),
      null,
      HealthAction.reviewConsent,
    ),
    (_, ServiceHealthReason.budgetPaused) => (
      l10n.healthHelperPaused(role, _date(resets)),
      l10n.healthBudgetPausedTodo,
      HealthAction.openUsage,
    ),
    (_, ServiceHealthReason.modelUnavailable) => (
      l10n.healthHelperNoModel(role, model),
      l10n.healthHelperNoModelTodo,
      null,
    ),
    (_, ServiceHealthReason.busy) => (l10n.healthHelperBusy(role), null, null),
    (_, ServiceHealthReason.databaseDown) => (
      l10n.healthDatabaseNeeded,
      null,
      null,
    ),
    _ => (l10n.healthHelperCantRun(role), null, null),
  };
  return HealthLine(
    icon: icon,
    name: name,
    status: s.reason == ServiceHealthReason.databaseDown
        ? HealthStatus.unknown
        : status,
    meaning: meaning,
    todo: todo,
    action: action,
  );
}

HealthLine _budget(AppLocalizations l10n, ServiceHealth s) {
  final status = _status(s.state);
  final percent = s.percentUsed ?? 0;
  final resets = _date(s.resetsOn);
  final (meaning, todo, action) = switch (s.reason) {
    ServiceHealthReason.consentWithdrawn => (
      l10n.healthBudgetNoConsent,
      null,
      HealthAction.reviewConsent,
    ),
    ServiceHealthReason.budgetPaused => (
      l10n.healthBudgetPaused(resets),
      l10n.healthBudgetPausedTodo,
      HealthAction.openUsage,
    ),
    ServiceHealthReason.budgetWarning => (
      l10n.healthBudgetWarning(percent, resets),
      null,
      HealthAction.openUsage,
    ),
    ServiceHealthReason.databaseDown => (l10n.healthDatabaseNeeded, null, null),
    _ => (l10n.healthBudgetOk(percent), null, null),
  };
  return HealthLine(
    icon: LucideIcons.wallet,
    name: l10n.healthAiBudget,
    status: s.reason == ServiceHealthReason.databaseDown
        ? HealthStatus.unknown
        : status,
    meaning: meaning,
    todo: todo,
    action: action,
  );
}

/// Your own AI, from its last calls: it's never called just to check, since
/// that would cost on the person's own account (FR-OWN-05).
HealthLine _ownAi(AppLocalizations l10n, ServiceHealth s) {
  final provider = s.model ?? '';
  final failing = s.state == ServiceHealthState.attention;
  final why = switch (s.reason) {
    ServiceHealthReason.keyRejected => l10n.ownAiFailureKey,
    ServiceHealthReason.modelUnavailable => l10n.ownAiFailureModel,
    ServiceHealthReason.busy => l10n.ownAiFailureBusy,
    ServiceHealthReason.unreachable => l10n.ownAiFailureUnavailable,
    _ => l10n.ownAiFailureOther,
  };
  return HealthLine(
    icon: LucideIcons.sparkles,
    name: l10n.healthOwnAi,
    status: _status(s.state),
    meaning: failing
        ? l10n.healthOwnAiFailing(provider, why)
        : s.lastOkAt == null
        ? l10n.healthOwnAiNoCalls(provider)
        : l10n.healthOwnAiOk(provider),
    todo: failing ? l10n.healthOwnAiTodo : null,
    action: HealthAction.openOwnAi,
  );
}

/// A date the API writes as 2026-12-01, as "1 Dec".
String _date(String? iso) {
  final parsed = iso == null ? null : DateTime.tryParse(iso);
  return parsed == null ? '' : DateFormat('d MMM').format(parsed);
}

/// Apple Health's row on iPhone (FR-IOS-04): iOS has no background permission
/// to check, and decides itself when data comes in the background, which is a
/// fact, not a fault.
HealthLine _appleHealth(AppLocalizations l10n, PhoneHealthConnect hc) {
  HealthLine line(
    HealthStatus status,
    String meaning, [
    HealthAction? action,
  ]) => HealthLine(
    icon: LucideIcons.heartPulse,
    name: l10n.syncTitleApple,
    status: status,
    meaning: meaning,
    action: action,
  );
  return switch (hc.availability) {
    null => line(HealthStatus.unknown, l10n.healthHcUnknown),
    HealthConnectAvailability.available when !hc.connected => line(
      HealthStatus.off,
      l10n.healthAppleNotConnected,
      HealthAction.connect,
    ),
    HealthConnectAvailability.available => line(
      HealthStatus.working,
      l10n.healthAppleOk,
    ),
    _ => line(HealthStatus.off, l10n.syncAppleUnavailable),
  };
}

HealthLine _healthConnect(AppLocalizations l10n, PhoneHealthConnect hc) {
  const icon = LucideIcons.heartPulse;
  final name = l10n.healthHealthConnect;
  HealthLine line(
    HealthStatus status,
    String meaning, [
    HealthAction? action,
    HealthAction? secondAction,
  ]) => HealthLine(
    icon: icon,
    name: name,
    status: status,
    meaning: meaning,
    action: action,
    secondAction: secondAction,
  );
  return switch (hc.availability) {
    null => line(HealthStatus.unknown, l10n.healthHcUnknown),
    HealthConnectAvailability.notInstalled => line(
      HealthStatus.off,
      l10n.healthHcNotInstalled,
      HealthAction.setUp,
    ),
    HealthConnectAvailability.needsUpdate => line(
      HealthStatus.attention,
      l10n.healthHcNeedsUpdate,
      HealthAction.setUp,
    ),
    HealthConnectAvailability.available when !hc.connected => line(
      HealthStatus.off,
      l10n.healthHcNotConnected,
      HealthAction.connect,
    ),
    // Not reading in the background is a choice the user can make
    // (FR-SET-05): once they say so, it isn't a warning.
    HealthConnectAvailability.available
        when hc.background == false && hc.backgroundWarningOff =>
      line(
        HealthStatus.working,
        l10n.healthHcNoBackgroundOk,
        HealthAction.warnAgain,
      ),
    HealthConnectAvailability.available when hc.background == false => line(
      HealthStatus.attention,
      l10n.healthHcNoBackground,
      HealthAction.seeWhich,
      HealthAction.dontWarn,
    ),
    HealthConnectAvailability.available => line(
      HealthStatus.working,
      l10n.healthHcOk,
    ),
  };
}

HealthLine _backgroundSync(
  AppLocalizations l10n,
  HealthReport report,
  DateTime now,
  _ServerRow server, {
  bool appleHealth = false,
}) {
  const icon = LucideIcons.refreshCw;
  final name = l10n.healthBackgroundSync;
  if (!report.healthConnect.connected) {
    return HealthLine(
      icon: icon,
      name: name,
      status: HealthStatus.off,
      meaning: appleHealth
          ? l10n.healthSyncNeedsAppleHealth
          : l10n.healthSyncNeedsHc,
    );
  }
  final syncTypes = report.syncTypes ?? const <TypeAndStatus>[];
  final quiet = quietGroups(syncTypes);
  final ignored = [
    for (final (type, s) in syncTypes)
      if (isIgnored(s)) type.label(l10n),
  ];
  return server(ServiceHealthKey.deviceSync, icon, name, (s) {
    final (status, meaning, todo, action) = _syncState(
      l10n,
      s,
      now,
      quiet,
      ignored,
    );
    return HealthLine(
      icon: icon,
      name: name,
      status: status,
      meaning: meaning,
      todo: todo,
      action: action,
      secondAction: action == HealthAction.ignoreQuiet
          ? HealthAction.seeWhich
          : null,
    );
  });
}

/// The device sync row's status, words, what to do and its action.
(HealthStatus, String, String?, HealthAction?) _syncState(
  AppLocalizations l10n,
  ServiceHealth s,
  DateTime now,
  List<QuietGroup> quiet,
  List<String> ignored,
) {
  final last = s.lastSyncedAt;
  final when = last == null ? '' : healthWhen(l10n, last, now);
  return switch (s.reason) {
    ServiceHealthReason.neverSynced => (
      HealthStatus.attention,
      l10n.healthSyncNever,
      null,
      HealthAction.syncNow,
    ),
    ServiceHealthReason.syncLate => (
      HealthStatus.attention,
      l10n.healthSyncLate(when),
      l10n.healthSyncLateTodo,
      HealthAction.syncNow,
    ),
    ServiceHealthReason.syncError => (
      HealthStatus.attention,
      l10n.healthSyncError(when),
      l10n.healthSyncErrorTodo,
      HealthAction.seeWhich,
    ),
    ServiceHealthReason.dataStale when quiet.isNotEmpty => (
      HealthStatus.attention,
      [for (final group in quiet) group.insight(l10n)].join('\n'),
      l10n.healthSyncStaleTodo,
      HealthAction.ignoreQuiet,
    ),
    ServiceHealthReason.dataStale => (
      HealthStatus.attention,
      l10n.healthSyncStale,
      null,
      HealthAction.seeWhich,
    ),
    ServiceHealthReason.databaseDown => (
      HealthStatus.unknown,
      l10n.healthDatabaseNeeded,
      null,
      null,
    ),
    _ => (
      _status(s.state),
      [
        l10n.healthSyncOk(when),
        if (ignored.isNotEmpty)
          l10n.healthSyncIgnoring(joinNames(l10n, ignored)),
      ].join(' '),
      null,
      null,
    ),
  };
}

HealthLine _waiting(
  AppLocalizations l10n,
  int count, {
  required bool offline,
}) => HealthLine(
  icon: LucideIcons.smartphone,
  name: l10n.healthSavedOnPhone,
  status: offline
      ? HealthStatus.offline
      : count == 0
      ? HealthStatus.working
      : HealthStatus.attention,
  meaning: count == 0
      ? l10n.healthWaitingNone
      : offline
      ? l10n.healthWaitingOffline(count)
      : l10n.healthWaitingOnline(count),
);
