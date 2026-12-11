-- Run once on an existing lease_view table before deploying the application update.
-- This adds the column only; rebuild from complete lease events whose PurchaseLocked
-- and SettlementCompleted include totalAmount.
ALTER TABLE lease_view
  ADD COLUMN total_amount DECIMAL(19,2) NOT NULL DEFAULT 0.00 AFTER period_seq;
