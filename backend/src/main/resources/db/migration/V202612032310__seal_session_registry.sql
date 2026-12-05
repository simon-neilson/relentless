-- A person's session categories, types and totals are encrypted with their own data key
-- (SPEC FR-KEY-01), as their measurement types are (V202612032230): bytea, starting with 0 (not yet
-- encrypted) or 1 (encrypted). Categories' and types' names, icons, descriptions, coach briefs,
-- prompts, other words, totals and headline totals; and the totals a source read, with their names
-- and units.
--
-- Stay readable: the keys, which are ids (a new category or type of the person's gets a random one,
-- so it says nothing of its name); whether one burns energy, counts as exercise or takes clinicians'
-- plans; which way is better; and what a set records, which are kinds from fixed lists.
--
-- A total's name can't be compared in the database once it's encrypted, so one reading a day is no
-- longer unique there: SessionProposals finds the day's reading in code, holding the type's row
-- while it does. The checks move to code too.

alter table session_category
    drop constraint if exists session_category_name_check,
    drop constraint if exists session_category_icon_check,
    drop constraint if exists session_category_description_check,
    drop constraint if exists session_category_coach_brief_check;
alter table session_category
    alter column icon drop default,
    alter column description drop default,
    alter column coach_brief drop default,
    alter column prompts drop default;
alter table session_category
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column icon type bytea using '\x00'::bytea || convert_to(icon, 'UTF8'),
    alter column description type bytea using '\x00'::bytea || convert_to(description, 'UTF8'),
    alter column coach_brief type bytea using '\x00'::bytea || convert_to(coach_brief, 'UTF8'),
    alter column prompts type bytea using '\x00'::bytea || convert_to(prompts::text, 'UTF8');
-- No icon, description, brief or prompts, waiting to be encrypted.
alter table session_category
    alter column icon set default '\x00'::bytea,
    alter column description set default '\x00'::bytea,
    alter column coach_brief set default '\x00'::bytea,
    alter column prompts set default '\x005b5d'::bytea;

alter table session_type
    drop constraint if exists session_type_name_check,
    drop constraint if exists session_type_icon_check;
alter table session_type alter column aliases drop default, alter column totals drop default;
alter table session_type
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column icon type bytea using '\x00'::bytea || convert_to(icon, 'UTF8'),
    alter column aliases type bytea using '\x00'::bytea || convert_to(to_jsonb(aliases)::text, 'UTF8'),
    alter column totals type bytea using '\x00'::bytea || convert_to(totals::text, 'UTF8'),
    alter column headline_total type bytea using '\x00'::bytea || convert_to(headline_total, 'UTF8'),
    alter column prompts type bytea using '\x00'::bytea || convert_to(prompts::text, 'UTF8');
-- No other words and no totals, waiting to be encrypted.
alter table session_type alter column aliases set default '\x005b5d'::bytea, alter column totals set default '\x005b5d'::bytea;

drop index if exists session_total_one_a_day;
alter table session_total
    drop constraint if exists session_total_name_check,
    drop constraint if exists session_total_value_check,
    drop constraint if exists session_total_unit_check;
alter table session_total
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column value type bytea using '\x00'::bytea || convert_to(value::text, 'UTF8'),
    alter column unit type bytea using '\x00'::bytea || convert_to(unit, 'UTF8');
-- Found by the type and the day, then by name in code.
create index session_total_by_type_and_day on session_total (session_type_id, occurred_on);
