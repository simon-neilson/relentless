import Flutter
import UIKit

@main
@objc class AppDelegate: FlutterAppDelegate, FlutterImplicitEngineDelegate {
  override func application(
    _ application: UIApplication,
    didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
  ) -> Bool {
    // Apple requires the background observers again at every launch (IPHONE.md §4).
    HealthKitBackground.shared.restore(store: HealthKitChannel.shared.store)
    return super.application(application, didFinishLaunchingWithOptions: launchOptions)
  }

  func didInitializeImplicitFlutterEngine(_ engineBridge: FlutterImplicitEngineBridge) {
    GeneratedPluginRegistrant.register(with: engineBridge.pluginRegistry)
    // The app's own channels.
    if let registrar = engineBridge.pluginRegistry.registrar(forPlugin: "RelentlessChannels") {
      HealthKitChannel.shared.register(with: registrar.messenger())
      PlatformChannels.register(with: registrar.messenger())
    }
  }
}
