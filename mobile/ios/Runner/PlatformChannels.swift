import CoreHaptics
import Flutter
import UIKit

/// The iPhone's side of the channels Android's MainActivity.kt answers, so the Dart that
/// calls them is the same on both (DESIGN IPHONE.md §5).
enum PlatformChannels {
  static func register(with messenger: FlutterBinaryMessenger) {
    SecureWindow.shared.register(with: messenger)
    RestHaptics.shared.register(with: messenger)
  }
}

/// `app.relentless/secure_window` (FR-PHOTO-09, FR-IOS-06). iOS doesn't let an app block
/// screenshots, so while a body photo is on screen the app is covered in the app switcher and
/// while the screen is recorded, mirrored or shared.
final class SecureWindow {
  static let shared = SecureWindow()

  private var secure = false
  private var cover: UIView?
  private var observers: [NSObjectProtocol] = []

  /// bg.base from docs/design/tokens.json, so the cover looks like the app.
  private static let midnight = UIColor(red: 7 / 255, green: 13 / 255, blue: 34 / 255, alpha: 1)

  func register(with messenger: FlutterBinaryMessenger) {
    let channel = FlutterMethodChannel(name: "app.relentless/secure_window", binaryMessenger: messenger)
    channel.setMethodCallHandler { [weak self] call, result in
      guard let self else { return result(false) }
      switch call.method {
      case "secure":
        self.setSecure(true)
        result(true)
      case "plain":
        self.setSecure(false)
        result(true)
      default:
        result(FlutterMethodNotImplemented)
      }
    }
  }

  private func setSecure(_ on: Bool) {
    secure = on
    observers.forEach { NotificationCenter.default.removeObserver($0) }
    observers = []
    guard on else { return hide() }
    let center = NotificationCenter.default
    observers = [
      center.addObserver(
        forName: UIApplication.willResignActiveNotification, object: nil, queue: .main
      ) { [weak self] _ in self?.show() },
      center.addObserver(
        forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main
      ) { [weak self] _ in self?.update() },
      center.addObserver(
        forName: UIScreen.capturedDidChangeNotification, object: nil, queue: .main
      ) { [weak self] _ in self?.update() },
    ]
    update()
  }

  private var window: UIWindow? {
    UIApplication.shared.connectedScenes
      .compactMap { $0 as? UIWindowScene }
      .flatMap { $0.windows }
      .first { $0.isKeyWindow }
  }

  private var captured: Bool {
    window?.traitCollection.sceneCaptureState == .active
  }

  private func update() {
    if secure && captured { show() } else { hide() }
  }

  private func show() {
    guard secure, cover == nil, let window else { return }
    let view = UIView(frame: window.bounds)
    view.backgroundColor = Self.midnight
    view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    window.addSubview(view)
    cover = view
  }

  private func hide() {
    cover?.removeFromSuperview()
    cover = nil
  }
}

/// `app.relentless/vibrate` (FR-TRN-10, FR-IOS-05): the rest buzz's pattern through the
/// iPhone's haptics while the app is open. The timings alternate off and on in milliseconds,
/// starting with a pause, as Android's waveforms do. False when the phone has no haptics, and
/// Dart falls back to its own.
final class RestHaptics {
  static let shared = RestHaptics()

  private var engine: CHHapticEngine?

  func register(with messenger: FlutterBinaryMessenger) {
    let channel = FlutterMethodChannel(name: "app.relentless/vibrate", binaryMessenger: messenger)
    channel.setMethodCallHandler { [weak self] call, result in
      guard call.method == "buzz" else { return result(FlutterMethodNotImplemented) }
      let args = call.arguments as? [String: Any]
      let timings = (args?["timings"] as? [NSNumber])?.map { $0.doubleValue / 1000 } ?? []
      result(self?.play(timings) ?? false)
    }
  }

  private func play(_ timings: [Double]) -> Bool {
    guard CHHapticEngine.capabilitiesForHardware().supportsHaptics, !timings.isEmpty else {
      return false
    }
    var events: [CHHapticEvent] = []
    var at = 0.0
    for (index, length) in timings.enumerated() {
      if index % 2 == 1 && length > 0 {
        events.append(
          CHHapticEvent(
            eventType: .hapticContinuous,
            parameters: [
              CHHapticEventParameter(parameterID: .hapticIntensity, value: 1),
              CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.5),
            ],
            relativeTime: at, duration: length))
      }
      at += length
    }
    do {
      let engine = try self.engine ?? CHHapticEngine()
      engine.isAutoShutdownEnabled = true
      try engine.start()
      self.engine = engine
      let player = try engine.makePlayer(with: CHHapticPattern(events: events, parameters: []))
      try player.start(atTime: CHHapticTimeImmediate)
      return true
    } catch {
      return false
    }
  }
}
