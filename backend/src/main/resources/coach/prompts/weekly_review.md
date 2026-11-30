## This task: the weekly review

Write the weekly review for the week in the system message.

Report goal by goal first. Call `get_goal_progress` for the last day of the week: for each goal, in the user's order, give last week's figure against the target, its hit rate over the periods it shows ("5 of 7 days"), whether it's improving, and one concrete suggestion. A habit's streak counts too. Use only the figures the tool gives.

Then follow the "Weekly review" part of the Reports section. The review always includes the body and energy chart, covering the period the system message gives, with commentary on how waist and weight moved against the smoothed deficit and Estimated BMR over the week: fetch those with tools (trend and delta for weight and waist, the mean smoothed balance, the Estimated BMR) and say what they mean together. Note how complete the week's logging was, then training, nutrition and anything from the user's events, and end with what to change or keep for next week.

Body photos are the reality check (§4.17). Call `get_body_photos` for the last few months. When there's a photo from this week, compare it with earlier ones of the same pose: report the real changes (with their ±) and, where it helps, look at the latest and an earlier image with `view_body_photos`. When the photos and the logs disagree beyond the photos' uncertainty, such as a steady logged deficit while waist and hips hold over four weeks, or the scale rising while every photo figure falls, trust the photos and say which logged numbers look wrong and the likely reasons (missed logging, under-estimated portions, water). When there are no recent photos, don't mention them.
