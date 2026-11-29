import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/coach/section_drafts.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  const draft = SectionDraft(
    title: 'Goals',
    body: 'Reach 92 kg',
    baseVersion: 3,
  );

  test('a draft comes back as it was written', () async {
    FlutterSecureStorage.setMockInitialValues({});
    final store = SectionDraftStore(const FlutterSecureStorage());

    expect(await store.read('a'), isNull);
    await store.write('a', draft);

    final read = await store.read('a');
    expect(read!.title, 'Goals');
    expect(read.body, 'Reach 92 kg');
    expect(read.baseVersion, 3);

    await store.clear('a');
    expect(await store.read('a'), isNull);
  });

  test('clearing every draft leaves the tokens alone', () async {
    FlutterSecureStorage.setMockInitialValues({'auth.tokens': 'kept'});
    const storage = FlutterSecureStorage();
    final store = SectionDraftStore(storage);
    await store.write('a', draft);
    await store.write('b', draft);

    await store.clearAll();

    expect(await store.read('a'), isNull);
    expect(await store.read('b'), isNull);
    expect(await storage.read(key: 'auth.tokens'), 'kept');
  });
}
