"""Writes sheet-sparse-logging.csv, the regression fixture for SPEC §5.7.

Run with: python3 -I make_sheet_fixture.py > sheet-sparse-logging.csv

It's shaped like the old Google Sheet's chart, 13 Dec 2025 to 8 Aug 2026:

- Weight and waist follow made-up fortnightly points, interpolated to days, with day-to-day
  scatter on the weigh-ins.
- The true energy use excluding activity is a steady 2,200 kcal, and intake is set so the weight
  change follows from it at 7,700 kcal per kg.
- From 1 June, logging thins out: about one day in four is logged, and the days that get logged are
  often only part-logged, about 1,100 kcal under the true intake. The rest are left unlogged.

That's the pattern that made the sheet's Estimated BMR fall to about 1,000 kcal in August.
"""

import datetime as dt
import random

random.seed(20260808)

START = dt.date(2025, 12, 13)
END = dt.date(2026, 8, 8)
TRUE_BMR = 2200.0
RHO = 7700.0
THIN_FROM = dt.date(2026, 6, 1)

weight_pts = [92.0, 91.2, 90.1, 89.4, 88.2, 87.9, 87.1, 86.8, 86.0, 86.4, 85.5, 85.2, 84.9, 84.3,
              84.1, 84.5, 84.2, 84.6]
waist_pts = [98.0, 97.1, 95.8, 95.0, 93.9, 93.4, 92.6, 92.0, 91.1, 90.7, 90.2, 89.6, 89.3, 89.0,
             89.1, 89.5, 89.2, 89.7]

days = (END - START).days
step = days / (len(weight_pts) - 1)


def interp(points, i):
    x = i / step
    k = min(int(x), len(points) - 2)
    f = x - k
    return points[k] + f * (points[k + 1] - points[k])


print("date,status,intake_kcal,provenance,active_kcal,weight_kg,waist_cm")
for i in range(days + 1):
    day = START + dt.timedelta(days=i)
    path = interp(weight_pts, i)
    slope = interp(weight_pts, min(i + 1, days)) - path
    active = round(random.uniform(550, 1150))
    true_intake = TRUE_BMR + active + RHO * slope + random.gauss(0, 250)

    thin = day >= THIN_FROM
    logged = random.random() < (0.25 if thin else 0.95)
    if logged:
        intake = true_intake - (1100 if thin else 0) + random.gauss(0, 120)
        status = "CLOSED"
        provenance = "ESTIMATED" if random.random() < 0.35 else "PRECISE"
        intake_s = str(round(intake))
    else:
        status = "UNLOGGED"
        provenance = ""
        intake_s = ""

    weighed = random.random() < (0.5 if thin else 0.85)
    weight_s = f"{path + random.gauss(0, 0.45):.1f}" if weighed else ""
    waist_s = f"{interp(waist_pts, i) + random.gauss(0, 0.5):.1f}" if day.weekday() == 0 else ""
    # The watch records active calories whether or not food was logged.
    print(f"{day.isoformat()},{status},{intake_s},{provenance},{active},{weight_s},{waist_s}")
