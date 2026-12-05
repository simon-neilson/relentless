import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// Sharing and People's calls to the server (SPEC §4.24), in one place: the
/// screens ask for what they need here and never call the API themselves
/// (code review of 5 Dec 2026). A test can stand in a fake for either.
final sharingRepositoryProvider = Provider<SharingRepository>(
  (ref) => SharingRepository(ref.watch(apiProvider)),
);

class SharingRepository {
  SharingRepository(this._api);

  final RelentlessApi _api;

  // --- Sharing my data with someone (FR-SHR-02 to 04) ---

  /// What sharing with the holder of [code] would show them, before agreeing.
  Future<SharingPreview> preview(String code) =>
      _api.sharing.postMeSharesPreview(body: SharingCodeRequest(code: code));

  Future<SharingEntry> share({
    required String code,
    required List<String> categoryIds,
    required bool body,
  }) => _api.sharing.postMeShares(
    body: SharingCreateRequest(
      code: code,
      categoryIds: categoryIds,
      body: body,
    ),
  );

  Future<SharingEntry> change(
    String shareId, {
    required List<String> categoryIds,
    required bool body,
  }) => _api.sharing.patchMeSharesById(
    id: shareId,
    body: SharingUpdateRequest(categoryIds: categoryIds, body: body),
  );

  Future<void> stop(String shareId) =>
      _api.sharing.deleteMeSharesById(id: shareId);

  // --- People who share with me (FR-SHR-05 to 07) ---

  Future<ManagerProfileResponse> manager() => _api.people.getMeManager();

  Future<ManagerProfileResponse> updateManager({
    required String displayName,
    required String title,
  }) => _api.people.patchMeManager(
    body: ManagerProfileUpdate(displayName: displayName, title: title),
  );

  Future<ManagerProfileResponse> setManagerOnly(bool managerOnly) => _api.people
      .putMeManagerOnly(body: ManagerOnlyRequest(managerOnly: managerOnly));

  Future<ManagerProfileResponse> agreeTerms(int? version) => _api.people
      .postMeManagerTerms(body: ManagerTermsRequest(version: version));

  Future<PeopleCode> newCode({
    required List<String> categoryKeys,
    required bool body,
  }) => _api.people.postPeopleCode(
    body: PeopleCodeRequest(categoryKeys: categoryKeys, body: body),
  );

  /// The manager's own label for a person; an empty one clears it.
  Future<void> label(String shareId, String label) =>
      _api.people.patchPeopleByShareId(
        shareId: shareId,
        body: PersonLabelRequest(label: label),
      );

  Future<void> remove(String shareId) =>
      _api.people.deletePeopleByShareId(shareId: shareId);

  // --- One person's shared data, read-only (FR-SHR-07) ---

  Future<PersonOverview> overview(String shareId) =>
      _api.people.getPeopleByShareIdOverview(shareId: shareId);

  Future<PersonSessions> sessions(String shareId) =>
      _api.people.getPeopleByShareIdSessions(shareId: shareId);

  Future<PersonSession> session(String shareId, String sessionId) =>
      _api.people.getPeopleByShareIdSessionsBySessionId(
        shareId: shareId,
        sessionId: sessionId,
      );

  Future<PersonExercises> exercises(String shareId) =>
      _api.people.getPeopleByShareIdExercises(shareId: shareId);

  Future<PersonExercise> exercise(String shareId, String exerciseId) =>
      _api.people.getPeopleByShareIdExercisesByExerciseId(
        shareId: shareId,
        exerciseId: exerciseId,
      );

  /// The active block's grid; null when no block of shared sessions runs.
  Future<PersonPlan?> plan(String shareId) async {
    try {
      return await _api.people.getPeopleByShareIdPlan(shareId: shareId);
    } on Object catch (error) {
      if (ApiProblem.from(error).status == 404) return null;
      rethrow;
    }
  }

  Future<PersonBody> body(String shareId, int days) =>
      _api.people.getPeopleByShareIdBody(shareId: shareId, days: days);
}
