-- Food entries' values are encrypted with the person's own data key (SPEC FR-KEY-01, ADR 0011).
--
-- Each value column becomes bytea. A stored value starts with a format byte: 0 is the value as
-- text, not yet encrypted; 1 is encrypted. Existing rows are moved across as 0, and the app's
-- sealing backfill encrypts them once the operator's switch is on (FR-KEY-14). The database can't
-- check encrypted values, so the entity checks them instead.

alter table food_entry
    drop constraint if exists food_entry_description_check,
    drop constraint if exists food_entry_quantity_check,
    drop constraint if exists food_entry_unit_check,
    drop constraint if exists food_entry_kcal_check,
    drop constraint if exists food_entry_protein_g_check,
    drop constraint if exists food_entry_carbs_g_check,
    drop constraint if exists food_entry_fat_g_check,
    drop constraint if exists food_entry_sugar_g_check,
    drop constraint if exists food_entry_fibre_g_check,
    drop constraint if exists food_entry_alcohol_std_check,
    drop constraint if exists food_entry_confidence_check;

alter table food_entry alter column assumptions drop default;

alter table food_entry
    alter column description type bytea using '\x00'::bytea || convert_to(description, 'UTF8'),
    alter column quantity type bytea using '\x00'::bytea || convert_to(quantity::text, 'UTF8'),
    alter column unit type bytea using '\x00'::bytea || convert_to(unit, 'UTF8'),
    alter column kcal type bytea using '\x00'::bytea || convert_to(kcal::text, 'UTF8'),
    alter column protein_g type bytea using '\x00'::bytea || convert_to(protein_g::text, 'UTF8'),
    alter column carbs_g type bytea using '\x00'::bytea || convert_to(carbs_g::text, 'UTF8'),
    alter column fat_g type bytea using '\x00'::bytea || convert_to(fat_g::text, 'UTF8'),
    alter column sugar_g type bytea using '\x00'::bytea || convert_to(sugar_g::text, 'UTF8'),
    alter column fibre_g type bytea using '\x00'::bytea || convert_to(fibre_g::text, 'UTF8'),
    alter column alcohol_std type bytea using '\x00'::bytea || convert_to(alcohol_std::text, 'UTF8'),
    alter column confidence type bytea using '\x00'::bytea || convert_to(confidence::text, 'UTF8'),
    alter column assumptions type bytea using '\x00'::bytea || convert_to(to_jsonb(assumptions)::text, 'UTF8');
