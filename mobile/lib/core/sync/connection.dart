import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Whether the phone can reach Relentless, as the last API call found
/// (NFR-UX-06). It starts hopeful: the first call that can't connect turns it
/// off, and the next answer of any kind turns it back on.
final onlineProvider = NotifierProvider<OnlineController, bool>(
  OnlineController.new,
);

class OnlineController extends Notifier<bool> {
  @override
  bool build() => true;

  /// The server answered.
  void reached() {
    if (!state) state = true;
  }

  /// A call couldn't reach the server.
  void unreachable() {
    if (state) state = false;
  }
}

/// Watches every call: an answer means online, a call that couldn't connect
/// means offline. A slow answer (a receive timeout) did reach the server, so
/// it says nothing either way.
class ReachabilityInterceptor extends Interceptor {
  ReachabilityInterceptor({
    required this.onReached,
    required this.onUnreachable,
  });

  final void Function() onReached;
  final void Function() onUnreachable;

  @override
  void onResponse(
    Response<dynamic> response,
    ResponseInterceptorHandler handler,
  ) {
    onReached();
    handler.next(response);
  }

  @override
  void onError(DioException err, ErrorInterceptorHandler handler) {
    if (err.response != null) {
      onReached();
    } else if (couldntConnect(err)) {
      onUnreachable();
    }
    handler.next(err);
  }

  /// The call never reached the server.
  static bool couldntConnect(DioException error) =>
      error.response == null &&
      error.type != DioExceptionType.cancel &&
      error.type != DioExceptionType.receiveTimeout &&
      error.type != DioExceptionType.badCertificate;
}
