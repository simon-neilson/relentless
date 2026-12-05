-- A library food's standard serve, in grams or millilitres, for a food per 100 g or per 100 ml
-- (SPEC FR-FOOD-05, D76). Sealed with the person's key like the food's other figures
-- (V202612032050): bytea, null when the food has no serve.
alter table food_item add column serve_size bytea;
