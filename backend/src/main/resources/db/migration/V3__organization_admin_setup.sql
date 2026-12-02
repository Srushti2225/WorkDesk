ALTER TABLE admin_setup_state
  ADD COLUMN organization_name VARCHAR(160) NULL;

UPDATE admin_setup_state
SET completed = TRUE
WHERE EXISTS (SELECT 1 FROM users WHERE role = 'ADMIN');
