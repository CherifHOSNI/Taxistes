-- A pseudonym the user chose instead of the generated one. It is shown as typed, in every language;
-- the generated key stays in app_user.pseudonym so clearing the custom one goes back to it.
-- (The driver profiles of plan §9.13 move to V11.)
ALTER TABLE app_user ADD COLUMN custom_pseudonym varchar(32);

-- two accounts cannot share a chosen pseudonym, whatever the case
CREATE UNIQUE INDEX uq_app_user_custom_pseudonym ON app_user (lower(custom_pseudonym));
