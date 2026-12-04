-- Pounds and kilograms (SPEC FR-TRN-49, D63). Weights are worked out in kg; a weight typed in lb is
-- kept as typed, with its unit. Units aren't health data, so they stay readable; the amount as typed
-- is sealed like the set's other figures (FR-KEY-01).

-- Each kind of weight has a default, starting from the units chosen before they were separate.
alter table app_user
    add column gym_weight_unit text,
    add column body_weight_unit text;
update app_user
set gym_weight_unit  = case when units = 'IMPERIAL' then 'LB' else 'KG' end,
    body_weight_unit = case when units = 'IMPERIAL' then 'LB' else 'KG' end;
alter table app_user
    alter column gym_weight_unit set default 'KG',
    alter column body_weight_unit set default 'KG',
    alter column gym_weight_unit set not null,
    alter column body_weight_unit set not null,
    add constraint app_user_gym_weight_unit_check check (gym_weight_unit in ('KG', 'LB')),
    add constraint app_user_body_weight_unit_check check (body_weight_unit in ('KG', 'LB'));

-- An exercise's own unit (null follows the default), and the units its step and base were set in.
alter table exercise
    add column weight_unit text check (weight_unit in ('KG', 'LB')),
    add column weight_step_unit text not null default 'KG' check (weight_step_unit in ('KG', 'LB')),
    add column base_load_unit text not null default 'KG' check (base_load_unit in ('KG', 'LB'));

-- The weight as typed and its unit. load_entered and load_counted stay in kg; a null amount is the
-- kg in load_entered, as every set before this was.
alter table set_entry
    add column entered_unit text not null default 'KG' check (entered_unit in ('KG', 'LB')),
    add column entered_amount bytea;
