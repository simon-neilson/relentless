package app.relentless.stats;

import app.relentless.user.WeightUnit;

/**
 * The body-weight unit the working is written in (SPEC FR-MEAS-02, D63). The maths is in kg; only
 * the words and figures shown are in the person's unit, bound for the length of a request with
 * {@link #UNIT}. Unbound, as for the coach and background work, it's kg.
 */
final class BodyUnit {

    /** The unit the working is shown in, while a request for it runs. */
    static final ScopedValue<WeightUnit> UNIT = ScopedValue.newInstance();

    /** Kilograms in a pound, exactly. */
    static final double KG_PER_LB = WeightUnit.KG_PER_LB.doubleValue();

    private BodyUnit() {}

    static WeightUnit unit() {
        return UNIT.isBound() ? UNIT.get() : WeightUnit.KG;
    }

    static boolean pounds() {
        return unit() == WeightUnit.LB;
    }

    /** A weight or a change in weight, given in kg, in the unit. */
    static double of(double kg) {
        return pounds() ? kg / KG_PER_LB : kg;
    }

    static Double of(Double kg) {
        return kg == null ? null : of(kg.doubleValue());
    }

    /** Something per kg, such as the kcal in a kilo of body weight, per the unit. */
    static double per(double perKg) {
        return pounds() ? perKg * KG_PER_LB : perKg;
    }

    /** "kg" or "lb". */
    static String symbol() {
        return unit().symbol();
    }

    /** "kilo" or "pound", for words such as "a kilo of body weight". */
    static String word() {
        return pounds() ? "pound" : "kilo";
    }

    /** A weight given in kg as "84.25 kg" or "185.74 lb", to {@code places}. */
    static String weight(double kg, int places) {
        return Fmt.number(of(kg), places) + " " + symbol();
    }

    /** A weigh-in given in kg as "84.2 kg", one or two places, or the same in lb. */
    static String weighIn(double kg) {
        return Fmt.weighIn(of(kg)) + " " + symbol();
    }

    /** {@code unit} as shown: lb for kg where the unit is pounds, and per lb for per kg. */
    static String label(String unit) {
        if (unit == null || !pounds()) {
            return unit;
        }
        return switch (unit) {
            case "kg" -> "lb";
            case "kcal/kg" -> "kcal/lb";
            default -> unit;
        };
    }

    /** A figure in {@code unit} as shown: converted when it's in kg, or per kg. */
    static Double value(Double value, String unit) {
        if (value == null || unit == null || !pounds()) {
            return value;
        }
        return switch (unit) {
            case "kg" -> of(value.doubleValue());
            case "kcal/kg" -> per(value.doubleValue());
            default -> value;
        };
    }
}
