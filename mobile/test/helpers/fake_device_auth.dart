import 'package:local_auth/local_auth.dart';
import 'package:relentless/features/lock/device_auth.dart';

/// The phone's biometric check, answered by the test.
class FakeDeviceAuth extends DeviceAuth {
  FakeDeviceAuth({this.available = true, this.succeeds = true})
    : super(LocalAuthentication());

  bool available;
  bool succeeds;
  int prompts = 0;

  @override
  Future<bool> isAvailable() async => available;

  @override
  Future<bool> authenticate(String reason) async {
    prompts++;
    return succeeds;
  }
}
