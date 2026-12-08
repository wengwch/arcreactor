ALTER TABLE port_forwarding
  ADD INDEX idx_port_forwarding_claim_phase (claim_id, phase);
