import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:file_selector/file_selector.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../settings/advanced_tools.dart';

/// Temporary testing tool (feedback item O3): save your profile, context
/// sections and interviews as a data set file, and load one into the account
/// you're signed in to. Shown in Data & privacy while this is on.
///
/// The switch is `--dart-define=TESTING_TOOLS=true`, which
/// tool/build_phone_apk.sh passes unless TESTING_TOOLS=false. The API has its
/// own switch (relentless.dataset.enabled). To remove the tool, see
/// "Profile data set (temporary)" in backend/README.md.
const testingToolsEnabled = bool.fromEnvironment('TESTING_TOOLS');

/// Shown when the build has them and Settings → Advanced → Show advanced
/// tools is on (app review, recommendation 6). Tests override this to show
/// the tools.
final testingToolsProvider = Provider<bool>(
  (ref) => testingToolsEnabled && ref.watch(advancedToolsProvider),
);

/// A data set file chosen to load. Null when nothing was chosen. Tests
/// replace it.
final chooseDataSetFileProvider = Provider<Future<Uint8List?> Function()>(
  (ref) => () async {
    final file = await openFile(
      acceptedTypeGroups: const [
        XTypeGroup(
          label: 'Relentless data set',
          extensions: ['json'],
          mimeTypes: ['application/json'],
        ),
      ],
    );
    return file?.readAsBytes();
  },
);

/// What loading a data set did, from the API.
typedef DataSetLoadResult = ({
  int sections,
  int ownItems,
  int coverageItems,
  int targets,
  int interviews,
  int? migratedFrom,
  List<String> notes,
});

final profileDataSetProvider = Provider<ProfileDataSetApi>(
  (ref) => ProfileDataSetApi(ref.watch(dioProvider)),
);

/// Plain Dio calls rather than the generated client, so the file is saved and
/// sent byte for byte: an older file must reach the API as it was written,
/// for the API to bring it up to date.
class ProfileDataSetApi {
  ProfileDataSetApi(this._dio);

  final Dio _dio;

  /// The data set as the API wrote it.
  Future<Uint8List> export() async {
    final response = await _dio.post<List<int>>(
      '/api/v1/me/dataset/export',
      options: securedOptions.copyWith(responseType: ResponseType.bytes),
    );
    return Uint8List.fromList(response.data ?? const []);
  }

  /// Loads a saved file into the signed-in account.
  Future<DataSetLoadResult> load(Uint8List file) async {
    final Object? body;
    try {
      body = jsonDecode(utf8.decode(file));
    } on FormatException {
      throw const FormatException('Not a JSON file');
    }
    final response = await _dio.post<Map<String, Object?>>(
      '/api/v1/me/dataset/import',
      data: body,
      options: securedOptions.copyWith(contentType: Headers.jsonContentType),
    );
    final result = response.data ?? const {};
    int count(String key) => (result[key] as num?)?.toInt() ?? 0;
    return (
      sections: count('sections'),
      ownItems: count('ownItems'),
      coverageItems: count('coverageItems'),
      targets: count('targets'),
      interviews: count('interviews'),
      migratedFrom: (result['migratedFrom'] as num?)?.toInt(),
      notes: [
        for (final note in (result['notes'] as List?) ?? const []) '$note',
      ],
    );
  }
}
