-- The personal libraries and the estimate caches are encrypted with the person's own data key
-- (SPEC FR-KEY-01), as entries are (V202612031720): bytea, starting with 0 (not yet encrypted) or
-- 1 (encrypted). Foods, meals and activities with their names, aliases and figures; the
-- nutritionist's estimates per food; and the estimates kept against the phrase the person used,
-- with how often each was used. A library item's basis, where an activity's burn was learned from,
-- a food's provenance and a meal's slot are kinds, and the model is the app's own name for where
-- numbers came from, so they stay readable.
--
-- A phrase or food can't be looked up in the database once it's encrypted, so the caches are no
-- longer unique on it: FoodEstimates and EstimateCache find it in code, and keep the latest when
-- two requests kept the same one at once. The entities check what the database checked.

alter table food_item
    drop constraint if exists food_item_name_check,
    drop constraint if exists food_item_serving_note_check,
    drop constraint if exists food_item_kcal_check,
    drop constraint if exists food_item_protein_g_check,
    drop constraint if exists food_item_carbs_g_check,
    drop constraint if exists food_item_fat_g_check,
    drop constraint if exists food_item_sugar_g_check,
    drop constraint if exists food_item_fibre_g_check,
    drop constraint if exists food_item_alcohol_std_check,
    drop constraint if exists food_item_use_count_check;
alter table food_item alter column aliases drop default, alter column use_count drop default;
alter table food_item
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column aliases type bytea using '\x00'::bytea || convert_to(to_jsonb(aliases)::text, 'UTF8'),
    alter column serving_note type bytea using '\x00'::bytea || convert_to(serving_note, 'UTF8'),
    alter column kcal type bytea using '\x00'::bytea || convert_to(kcal::text, 'UTF8'),
    alter column protein_g type bytea using '\x00'::bytea || convert_to(protein_g::text, 'UTF8'),
    alter column carbs_g type bytea using '\x00'::bytea || convert_to(carbs_g::text, 'UTF8'),
    alter column fat_g type bytea using '\x00'::bytea || convert_to(fat_g::text, 'UTF8'),
    alter column sugar_g type bytea using '\x00'::bytea || convert_to(sugar_g::text, 'UTF8'),
    alter column fibre_g type bytea using '\x00'::bytea || convert_to(fibre_g::text, 'UTF8'),
    alter column alcohol_std type bytea using '\x00'::bytea || convert_to(alcohol_std::text, 'UTF8'),
    alter column use_count type bytea using '\x00'::bytea || convert_to(use_count::text, 'UTF8');
-- No aliases and never used, waiting to be encrypted.
alter table food_item alter column aliases set default '\x005b5d'::bytea, alter column use_count set default '\x0030'::bytea;

alter table meal_template
    drop constraint if exists meal_template_name_check,
    drop constraint if exists meal_template_use_count_check;
alter table meal_template alter column use_count drop default;
alter table meal_template
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column items type bytea using '\x00'::bytea || convert_to(items::text, 'UTF8'),
    alter column use_count type bytea using '\x00'::bytea || convert_to(use_count::text, 'UTF8');
alter table meal_template alter column use_count set default '\x0030'::bytea;

alter table activity_item
    drop constraint if exists activity_item_name_check,
    drop constraint if exists activity_item_type_check,
    drop constraint if exists activity_item_typical_active_kcal_check,
    drop constraint if exists activity_item_typical_duration_min_check,
    drop constraint if exists activity_item_samples_check,
    drop constraint if exists activity_item_use_count_check;
alter table activity_item
    alter column aliases drop default,
    alter column samples drop default,
    alter column use_count drop default;
alter table activity_item
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column aliases type bytea using '\x00'::bytea || convert_to(to_jsonb(aliases)::text, 'UTF8'),
    alter column type type bytea using '\x00'::bytea || convert_to(type, 'UTF8'),
    alter column typical_active_kcal type bytea
        using '\x00'::bytea || convert_to(typical_active_kcal::text, 'UTF8'),
    alter column typical_duration_min type bytea
        using '\x00'::bytea || convert_to(typical_duration_min::text, 'UTF8'),
    alter column samples type bytea using '\x00'::bytea || convert_to(samples::text, 'UTF8'),
    alter column use_count type bytea using '\x00'::bytea || convert_to(use_count::text, 'UTF8');
alter table activity_item
    alter column aliases set default '\x005b5d'::bytea,
    alter column samples set default '\x0031'::bytea,
    alter column use_count set default '\x0030'::bytea;

alter table estimate_cache
    drop constraint if exists estimate_cache_user_id_phrase_normalised_key,
    drop constraint if exists estimate_cache_phrase_normalised_check,
    drop constraint if exists estimate_cache_hits_check;
alter table estimate_cache alter column hits drop default;
alter table estimate_cache
    alter column phrase_normalised type bytea using '\x00'::bytea || convert_to(phrase_normalised, 'UTF8'),
    alter column result type bytea using '\x00'::bytea || convert_to(result::text, 'UTF8'),
    alter column hits type bytea using '\x00'::bytea || convert_to(hits::text, 'UTF8');
alter table estimate_cache alter column hits set default '\x0030'::bytea;
-- Found by the person, then by phrase in code.
create index estimate_cache_user_idx on estimate_cache (user_id);

alter table food_estimate
    drop constraint if exists food_estimate_user_id_food_normalised_basis_key,
    drop constraint if exists food_estimate_food_normalised_check,
    drop constraint if exists food_estimate_basis_check,
    drop constraint if exists food_estimate_description_check,
    drop constraint if exists food_estimate_protein_g_check,
    drop constraint if exists food_estimate_carbs_g_check,
    drop constraint if exists food_estimate_fat_g_check,
    drop constraint if exists food_estimate_sugar_g_check,
    drop constraint if exists food_estimate_fibre_g_check,
    drop constraint if exists food_estimate_alcohol_std_check,
    drop constraint if exists food_estimate_confidence_check,
    drop constraint if exists food_estimate_hits_check;
alter table food_estimate alter column assumptions drop default, alter column hits drop default;
alter table food_estimate
    alter column food_normalised type bytea using '\x00'::bytea || convert_to(food_normalised, 'UTF8'),
    alter column basis type bytea using '\x00'::bytea || convert_to(basis, 'UTF8'),
    alter column description type bytea using '\x00'::bytea || convert_to(description, 'UTF8'),
    alter column protein_g type bytea using '\x00'::bytea || convert_to(protein_g::text, 'UTF8'),
    alter column carbs_g type bytea using '\x00'::bytea || convert_to(carbs_g::text, 'UTF8'),
    alter column fat_g type bytea using '\x00'::bytea || convert_to(fat_g::text, 'UTF8'),
    alter column sugar_g type bytea using '\x00'::bytea || convert_to(sugar_g::text, 'UTF8'),
    alter column fibre_g type bytea using '\x00'::bytea || convert_to(fibre_g::text, 'UTF8'),
    alter column alcohol_std type bytea using '\x00'::bytea || convert_to(alcohol_std::text, 'UTF8'),
    alter column confidence type bytea using '\x00'::bytea || convert_to(confidence::text, 'UTF8'),
    alter column assumptions type bytea using '\x00'::bytea || convert_to(assumptions::text, 'UTF8'),
    alter column hits type bytea using '\x00'::bytea || convert_to(hits::text, 'UTF8');
alter table food_estimate
    alter column assumptions set default '\x005b5d'::bytea,
    alter column hits set default '\x0030'::bytea;
create index food_estimate_user_idx on food_estimate (user_id);
