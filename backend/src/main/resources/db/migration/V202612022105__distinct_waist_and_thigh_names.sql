-- Two waists and two thighs are different measurements, named so they can't be mixed up
-- (FR-MEAS-01, FR-MEAS-07): waist at navel and waist at midpoint, mid-thigh and upper thigh.
-- The new types are seeded on next use; here the existing seeded ones take their new names,
-- unless the person has renamed them.
update measurement_type set label = 'Waist at navel' where key = 'waist' and seeded and label = 'Waist';
update measurement_type set label = 'Mid-thigh' where key = 'thigh' and seeded and label = 'Thigh';

-- "thigh 61" still means mid-thigh, as it always has.
update measurement_type set aliases = array_append(aliases, 'thigh')
where key = 'thigh' and seeded and not ('thigh' = any (aliases));
