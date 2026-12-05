import Flutter
import HealthKit
import UIKit

/// Apple Health for the sync engine (SPEC FR-IOS-03, FR-IOS-04, DESIGN IPHONE.md §3), on the
/// channel `app.relentless/healthkit`. It only reads and hands samples over as plain maps: the
/// rules (mapping, sleep grouping, larger wins) are Dart, where the Linux tests cover them.
///
/// Every sample carries its app's bundle ID (`sourceRevision.source.bundleIdentifier`) and its
/// device's model, never the names people give their phones (`source.name`, `HKDevice.name`).
final class HealthKitChannel: NSObject {
  static let name = "app.relentless/healthkit"

  let store = HKHealthStore()

  /// One for the app: the main engine and each background run's engine talk to it.
  static let shared = HealthKitChannel()

  func register(with messenger: FlutterBinaryMessenger) {
    let channel = FlutterMethodChannel(name: Self.name, binaryMessenger: messenger)
    channel.setMethodCallHandler { [weak self] call, result in
      guard let self else { return result(nil) }
      let args = call.arguments as? [String: Any] ?? [:]
      switch call.method {
      case "available":
        result(HKHealthStore.isHealthDataAvailable())
      case "requestRead":
        self.requestRead(Self.types(args), result: result)
      case "asked":
        self.asked(Self.types(args), result: result)
      case "samples":
        self.samples(args, result: result)
      case "anchor":
        self.anchor(args, result: result)
      case "changes":
        self.changes(args, result: result)
      case "hourly":
        self.hourly(args, result: result)
      case "total":
        self.total(args, result: result)
      case "enableBackground":
        HealthKitBackground.shared.enable(Self.types(args), store: self.store)
        result(true)
      case "disableBackground":
        HealthKitBackground.shared.disable(store: self.store)
        result(nil)
      case "backgroundDone":
        HealthKitBackground.shared.finished()
        result(nil)
      case "openHealthApp":
        if let url = URL(string: "x-apple-health://") {
          UIApplication.shared.open(url)
        }
        result(nil)
      default:
        result(FlutterMethodNotImplemented)
      }
    }
  }

  // MARK: - Types and units

  static func types(_ args: [String: Any]) -> [String] {
    args["types"] as? [String] ?? []
  }

  /// The HealthKit type for one of the registry's names (`health-connect-types.yml`).
  static func sampleType(_ name: String) -> HKSampleType? {
    if name == "HKWorkoutType" { return HKObjectType.workoutType() }
    if name == HKCategoryTypeIdentifier.sleepAnalysis.rawValue {
      return HKObjectType.categoryType(forIdentifier: .sleepAnalysis)
    }
    if name == HKCorrelationTypeIdentifier.bloodPressure.rawValue {
      return HKObjectType.correlationType(forIdentifier: .bloodPressure)
    }
    return HKObjectType.quantityType(forIdentifier: HKQuantityTypeIdentifier(rawValue: name))
  }

  /// What the app asks permission to read: a correlation is read through its parts.
  static func readTypes(_ names: [String]) -> Set<HKObjectType> {
    var types = Set<HKObjectType>()
    for name in names {
      if name == HKCorrelationTypeIdentifier.bloodPressure.rawValue {
        if let systolic = HKObjectType.quantityType(forIdentifier: .bloodPressureSystolic) {
          types.insert(systolic)
        }
        if let diastolic = HKObjectType.quantityType(forIdentifier: .bloodPressureDiastolic) {
          types.insert(diastolic)
        }
      } else if let type = sampleType(name) {
        types.insert(type)
      }
    }
    return types
  }

  /// The unit each quantity arrives in: the registry's, except that fractions (oxygen
  /// saturation, body fat) stay fractions and glucose is mg/dL, which Dart converts.
  static func unit(_ identifier: HKQuantityTypeIdentifier) -> HKUnit {
    switch identifier {
    case .stepCount, .flightsClimbed:
      return .count()
    case .activeEnergyBurned, .basalEnergyBurned:
      return .kilocalorie()
    case .distanceWalkingRunning:
      return .meter()
    case .heartRate, .restingHeartRate, .respiratoryRate:
      return HKUnit.count().unitDivided(by: .minute())
    case .heartRateVariabilitySDNN:
      return .secondUnit(with: .milli)
    case .oxygenSaturation, .bodyFatPercentage:
      return .percent()
    case .bodyMass, .leanBodyMass:
      return .gramUnit(with: .kilo)
    case .waistCircumference:
      return .meterUnit(with: .centi)
    case .bodyTemperature:
      return .degreeCelsius()
    case .vo2Max:
      return HKUnit(from: "ml/kg*min")
    case .bloodGlucose:
      return HKUnit(from: "mg/dL")
    case .dietaryWater:
      return .liter()
    case .bloodPressureSystolic, .bloodPressureDiastolic:
      return .millimeterOfMercury()
    default:
      return .count()
    }
  }

  // MARK: - Permission

  /// Shows Apple Health's sheet for these types. iOS never says what was allowed, so true
  /// means only that the sheet was dealt with.
  private func requestRead(_ names: [String], result: @escaping FlutterResult) {
    store.requestAuthorization(toShare: nil, read: Self.readTypes(names)) { success, _ in
      DispatchQueue.main.async { result(success) }
    }
  }

  /// Whether the sheet has been shown for these types, which is all iOS says (FR-IOS-03).
  private func asked(_ names: [String], result: @escaping FlutterResult) {
    store.getRequestStatusForAuthorization(toShare: [], read: Self.readTypes(names)) {
      status, _ in
      DispatchQueue.main.async { result(status == .unnecessary) }
    }
  }

  // MARK: - Reading

  private static func date(_ value: Any?) -> Date? {
    guard let millis = value as? NSNumber else { return nil }
    return Date(timeIntervalSince1970: millis.doubleValue / 1000)
  }

  private static func millis(_ date: Date) -> Int64 {
    Int64((date.timeIntervalSince1970 * 1000).rounded())
  }

  /// Every sample of a type that started between `from` and `to`.
  private func samples(_ args: [String: Any], result: @escaping FlutterResult) {
    guard let name = args["type"] as? String, let type = Self.sampleType(name),
      let from = Self.date(args["from"]), let to = Self.date(args["to"])
    else { return result(FlutterError(code: "args", message: "type, from and to", details: nil)) }
    let predicate = HKQuery.predicateForSamples(withStart: from, end: to, options: .strictStartDate)
    let sort = NSSortDescriptor(key: HKSampleSortIdentifierStartDate, ascending: true)
    let query = HKSampleQuery(
      sampleType: type, predicate: predicate, limit: HKObjectQueryNoLimit,
      sortDescriptors: [sort]
    ) { _, found, error in
      DispatchQueue.main.async {
        if let error { return result(Self.failure(error)) }
        result((found ?? []).compactMap { Self.map($0, name: name) })
      }
    }
    store.execute(query)
  }

  /// The anchor that reads only what arrives from now on: an anchored query over nothing.
  private func anchor(_ args: [String: Any], result: @escaping FlutterResult) {
    guard let name = args["type"] as? String, let type = Self.sampleType(name) else {
      return result(FlutterError(code: "args", message: "type", details: nil))
    }
    let nothing = HKQuery.predicateForSamples(
      withStart: Date.distantFuture, end: Date.distantFuture, options: [])
    let query = HKAnchoredObjectQuery(
      type: type, predicate: nothing, anchor: nil, limit: 1
    ) { _, _, _, anchor, error in
      DispatchQueue.main.async {
        if let error { return result(Self.failure(error)) }
        result(Self.encode(anchor))
      }
    }
    store.execute(query)
  }

  /// What was added and deleted since an anchor, a page at a time.
  private func changes(_ args: [String: Any], result: @escaping FlutterResult) {
    guard let name = args["type"] as? String, let type = Self.sampleType(name) else {
      return result(FlutterError(code: "args", message: "type", details: nil))
    }
    let limit = args["limit"] as? Int ?? 2000
    let anchor = Self.decode(args["anchor"] as? String)
    let query = HKAnchoredObjectQuery(
      type: type, predicate: nil, anchor: anchor, limit: limit
    ) { _, added, deleted, next, error in
      DispatchQueue.main.async {
        if let error { return result(Self.failure(error)) }
        var page: [String: Any] = [
          "added": (added ?? []).compactMap { Self.map($0, name: name) },
          "deleted": (deleted ?? []).map { $0.uuid.uuidString },
          "more": (added?.count ?? 0) + (deleted?.count ?? 0) >= limit,
        ]
        if let encoded = Self.encode(next) { page["anchor"] = encoded }
        result(page)
      }
    }
    store.execute(query)
  }

  /// Apple Health's own hourly totals, across every app with its overlap removed: the
  /// combined candidate of FR-DEV-11.
  private func hourly(_ args: [String: Any], result: @escaping FlutterResult) {
    guard let name = args["type"] as? String,
      let type = HKObjectType.quantityType(forIdentifier: HKQuantityTypeIdentifier(rawValue: name)),
      let from = Self.date(args["from"]), let to = Self.date(args["to"])
    else { return result(FlutterError(code: "args", message: "type, from and to", details: nil)) }
    let unit = Self.unit(HKQuantityTypeIdentifier(rawValue: name))
    let start = Calendar.current.dateInterval(of: .hour, for: from)?.start ?? from
    let query = HKStatisticsCollectionQuery(
      quantityType: type,
      quantitySamplePredicate: HKQuery.predicateForSamples(withStart: from, end: to, options: []),
      options: .cumulativeSum, anchorDate: start, intervalComponents: DateComponents(hour: 1))
    query.initialResultsHandler = { _, collection, error in
      var hours: [[String: Any]] = []
      collection?.enumerateStatistics(from: start, to: to) { statistics, _ in
        if let sum = statistics.sumQuantity() {
          hours.append([
            "start": Self.millis(statistics.startDate), "value": sum.doubleValue(for: unit),
          ])
        }
      }
      DispatchQueue.main.async {
        if let error { return result(Self.failure(error)) }
        result(hours)
      }
    }
    store.execute(query)
  }

  /// Apple Health's total of a cumulative type over one period, such as a workout.
  private func total(_ args: [String: Any], result: @escaping FlutterResult) {
    guard let name = args["type"] as? String,
      let type = HKObjectType.quantityType(forIdentifier: HKQuantityTypeIdentifier(rawValue: name)),
      let from = Self.date(args["from"]), let to = Self.date(args["to"])
    else { return result(FlutterError(code: "args", message: "type, from and to", details: nil)) }
    let unit = Self.unit(HKQuantityTypeIdentifier(rawValue: name))
    let query = HKStatisticsQuery(
      quantityType: type,
      quantitySamplePredicate: HKQuery.predicateForSamples(withStart: from, end: to, options: []),
      options: .cumulativeSum
    ) { _, statistics, error in
      DispatchQueue.main.async {
        if let error {
          // No data is an error to HealthKit; to the engine it's nothing.
          if (error as? HKError)?.code == .errorNoData { return result(nil) }
          return result(Self.failure(error))
        }
        result(statistics?.sumQuantity()?.doubleValue(for: unit))
      }
    }
    store.execute(query)
  }

  // MARK: - Samples as maps

  private static func map(_ object: HKObject, name: String) -> [String: Any]? {
    guard let sample = object as? HKSample else { return nil }
    var map: [String: Any] = [
      "uuid": sample.uuid.uuidString,
      "type": name,
      "start": millis(sample.startDate),
      "end": millis(sample.endDate),
    ]
    // The app (bundle ID) and the device's model only: never a name a person chose.
    map["source"] = sample.sourceRevision.source.bundleIdentifier
    if let model = sample.device?.model { map["device"] = model }
    switch sample {
    case let quantity as HKQuantitySample:
      let identifier = HKQuantityTypeIdentifier(rawValue: quantity.quantityType.identifier)
      map["value"] = quantity.quantity.doubleValue(for: unit(identifier))
    case let correlation as HKCorrelation:
      for part in correlation.objects {
        guard let quantity = part as? HKQuantitySample else { continue }
        let unit = HKUnit.millimeterOfMercury()
        switch quantity.quantityType.identifier {
        case HKQuantityTypeIdentifier.bloodPressureSystolic.rawValue:
          map["value"] = quantity.quantity.doubleValue(for: unit)
        case HKQuantityTypeIdentifier.bloodPressureDiastolic.rawValue:
          map["value2"] = quantity.quantity.doubleValue(for: unit)
        default:
          break
        }
      }
    case let category as HKCategorySample:
      map["category"] = category.value
    case let workout as HKWorkout:
      map["activity"] = activityName(workout.workoutActivityType)
      let distance = HKQuantityType.quantityType(forIdentifier: .distanceWalkingRunning)
        .flatMap { workout.statistics(for: $0)?.sumQuantity() }
      if let metres = distance?.doubleValue(for: .meter()) { map["distance"] = metres }
    default:
      break
    }
    return map
  }

  /// The exercise type in the names Health Connect's records use, so the server reads both
  /// hubs' sessions alike.
  static func activityName(_ type: HKWorkoutActivityType) -> String {
    switch type {
    case .americanFootball: return "AMERICAN_FOOTBALL"
    case .archery: return "ARCHERY"
    case .australianFootball: return "AUSTRALIAN_FOOTBALL"
    case .badminton: return "BADMINTON"
    case .baseball: return "BASEBALL"
    case .basketball: return "BASKETBALL"
    case .bowling: return "BOWLING"
    case .boxing: return "BOXING"
    case .climbing: return "CLIMBING"
    case .cricket: return "CRICKET"
    case .crossTraining: return "CROSS_TRAINING"
    case .curling: return "CURLING"
    case .cycling: return "BIKING"
    case .elliptical: return "ELLIPTICAL"
    case .equestrianSports: return "EQUESTRIAN_SPORTS"
    case .fencing: return "FENCING"
    case .fishing: return "FISHING"
    case .functionalStrengthTraining: return "FUNCTIONAL_STRENGTH_TRAINING"
    case .golf: return "GOLF"
    case .gymnastics: return "GYMNASTICS"
    case .handball: return "HANDBALL"
    case .hiking: return "HIKING"
    case .hockey: return "HOCKEY"
    case .hunting: return "HUNTING"
    case .lacrosse: return "LACROSSE"
    case .martialArts: return "MARTIAL_ARTS"
    case .mindAndBody: return "MIND_AND_BODY"
    case .paddleSports: return "PADDLE_SPORTS"
    case .play: return "PLAY"
    case .preparationAndRecovery: return "PREPARATION_AND_RECOVERY"
    case .racquetball: return "RACQUETBALL"
    case .rowing: return "ROWING"
    case .rugby: return "RUGBY"
    case .running: return "RUNNING"
    case .sailing: return "SAILING"
    case .skatingSports: return "SKATING"
    case .snowSports: return "SNOW_SPORTS"
    case .soccer: return "SOCCER"
    case .softball: return "SOFTBALL"
    case .squash: return "SQUASH"
    case .stairClimbing: return "STAIR_CLIMBING"
    case .surfingSports: return "SURFING"
    case .swimming: return "SWIMMING"
    case .tableTennis: return "TABLE_TENNIS"
    case .tennis: return "TENNIS"
    case .trackAndField: return "TRACK_AND_FIELD"
    case .traditionalStrengthTraining: return "STRENGTH_TRAINING"
    case .volleyball: return "VOLLEYBALL"
    case .walking: return "WALKING"
    case .waterFitness: return "WATER_FITNESS"
    case .waterPolo: return "WATER_POLO"
    case .waterSports: return "WATER_SPORTS"
    case .wrestling: return "WRESTLING"
    case .yoga: return "YOGA"
    case .barre: return "BARRE"
    case .coreTraining: return "CORE_TRAINING"
    case .crossCountrySkiing: return "CROSS_COUNTRY_SKIING"
    case .downhillSkiing: return "DOWNHILL_SKIING"
    case .flexibility: return "FLEXIBILITY"
    case .highIntensityIntervalTraining: return "HIGH_INTENSITY_INTERVAL_TRAINING"
    case .jumpRope: return "JUMP_ROPE"
    case .kickboxing: return "KICKBOXING"
    case .pilates: return "PILATES"
    case .snowboarding: return "SNOWBOARDING"
    case .stairs: return "STAIRS"
    case .stepTraining: return "STEP_TRAINING"
    case .wheelchairWalkPace: return "WHEELCHAIR_WALK_PACE"
    case .wheelchairRunPace: return "WHEELCHAIR_RUN_PACE"
    case .taiChi: return "TAI_CHI"
    case .mixedCardio: return "MIXED_CARDIO"
    case .handCycling: return "HAND_CYCLING"
    case .discSports: return "DISC_SPORTS"
    case .fitnessGaming: return "FITNESS_GAMING"
    case .cardioDance: return "CARDIO_DANCE"
    case .socialDance: return "SOCIAL_DANCE"
    case .pickleball: return "PICKLEBALL"
    case .cooldown: return "COOLDOWN"
    case .underwaterDiving: return "UNDERWATER_DIVING"
    default: return "OTHER"
    }
  }

  // MARK: - Anchors and errors

  private static func encode(_ anchor: HKQueryAnchor?) -> String? {
    guard let anchor,
      let data = try? NSKeyedArchiver.archivedData(
        withRootObject: anchor, requiringSecureCoding: true)
    else { return nil }
    return data.base64EncodedString()
  }

  private static func decode(_ text: String?) -> HKQueryAnchor? {
    guard let text, let data = Data(base64Encoded: text) else { return nil }
    return try? NSKeyedUnarchiver.unarchivedObject(ofClass: HKQueryAnchor.self, from: data)
  }

  /// No detail that could hold health data: the code is enough for the engine's report.
  private static func failure(_ error: Error) -> FlutterError {
    let code = (error as? HKError)?.code
    // Reading while the phone is locked: normal, and left for the next run (IPHONE.md §4).
    if code == .errorDatabaseInaccessible {
      return FlutterError(code: "locked", message: nil, details: nil)
    }
    return FlutterError(code: "healthkit", message: "HealthKit error \(code?.rawValue ?? -1)", details: nil)
  }
}

/// Background delivery (FR-IOS-04, IPHONE.md §4): Apple Health wakes the app when new data of a
/// synced type arrives. Each wake starts a headless Flutter engine at the Dart entry point
/// `healthKitBackgroundSync`, which syncs and says when it's done; iOS's completion handler is
/// called then, or after 25 seconds, whichever comes first.
final class HealthKitBackground {
  static let shared = HealthKitBackground()

  /// The types last enabled, kept so the observers can be registered again at every launch,
  /// as Apple requires.
  private static let typesKey = "relentless.healthkit.backgroundTypes"

  private var engine: FlutterEngine?
  private var completions: [HKObserverQueryCompletionHandler] = []
  private var timeout: DispatchWorkItem?

  func enable(_ names: [String], store: HKHealthStore) {
    UserDefaults.standard.set(names, forKey: Self.typesKey)
    observe(names, store: store)
  }

  /// At launch: observe the types enabled before.
  func restore(store: HKHealthStore) {
    let names = UserDefaults.standard.stringArray(forKey: Self.typesKey) ?? []
    if !names.isEmpty { observe(names, store: store) }
  }

  /// Disconnecting: no more observers or wake-ups.
  func disable(store: HKHealthStore) {
    UserDefaults.standard.removeObject(forKey: Self.typesKey)
    observing.values.forEach { store.stop($0) }
    observing.removeAll()
    store.disableAllBackgroundDelivery { _, _ in }
  }

  private var observing: [String: HKObserverQuery] = [:]

  private func observe(_ names: [String], store: HKHealthStore) {
    for name in names where observing[name] == nil {
      guard let type = HealthKitChannel.sampleType(name) else { continue }
      let query = HKObserverQuery(sampleType: type, predicate: nil) { [weak self] _, done, error in
        guard error == nil else { return done() }
        DispatchQueue.main.async { self?.wake(done) }
      }
      observing[name] = query
      store.execute(query)
      store.enableBackgroundDelivery(for: type, frequency: .hourly) { _, _ in }
    }
  }

  private func wake(_ done: @escaping HKObserverQueryCompletionHandler) {
    // While the app is open it syncs on its own: no second engine.
    if UIApplication.shared.applicationState == .active { return done() }
    completions.append(done)
    if engine != nil { return }
    let engine = FlutterEngine(name: "healthkit-background", project: nil, allowHeadlessExecution: true)
    self.engine = engine
    engine.run(
      withEntrypoint: "healthKitBackgroundSync",
      libraryURI: "package:relentless/features/health_connect/sync/background_sync.dart")
    GeneratedPluginRegistrant.register(with: engine)
    HealthKitChannel.shared.register(with: engine.binaryMessenger)
    let timeout = DispatchWorkItem { [weak self] in self?.finished() }
    self.timeout = timeout
    DispatchQueue.main.asyncAfter(deadline: .now() + 25, execute: timeout)
  }

  /// Dart finished, or time ran out: tell iOS, and let the engine go.
  func finished() {
    timeout?.cancel()
    timeout = nil
    let waiting = completions
    completions = []
    waiting.forEach { $0() }
    engine?.destroyContext()
    engine = nil
  }
}
