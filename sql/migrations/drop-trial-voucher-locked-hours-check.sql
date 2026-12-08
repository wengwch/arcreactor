-- Run once on existing voucher tables that have this check constraint.
ALTER TABLE trial_voucher DROP CHECK chk_trial_voucher_locked_hours;
