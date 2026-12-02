CREATE TABLE organizations (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(160) NOT NULL,
  registration_code VARCHAR(32) NOT NULL,
  registration_code_active BOOLEAN NOT NULL DEFAULT TRUE,
  active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_organizations_name UNIQUE (name),
  CONSTRAINT uk_organizations_registration_code UNIQUE (registration_code)
);

INSERT INTO organizations (name, registration_code, registration_code_active, active)
SELECT COALESCE(NULLIF(organization_name, ''), 'WorkDesk Organization'),
       CONCAT('MIG-', UPPER(HEX(RANDOM_BYTES(8)))), TRUE, TRUE
FROM admin_setup_state WHERE id = 1;

ALTER TABLE users ADD COLUMN organization_id BIGINT NULL;
ALTER TABLE tickets ADD COLUMN organization_id BIGINT NULL;
ALTER TABLE comments ADD COLUMN organization_id BIGINT NULL;
ALTER TABLE ticket_history ADD COLUMN organization_id BIGINT NULL;

UPDATE users SET organization_id = (SELECT id FROM organizations ORDER BY id LIMIT 1) WHERE organization_id IS NULL;
UPDATE tickets SET organization_id = (SELECT id FROM organizations ORDER BY id LIMIT 1) WHERE organization_id IS NULL;
UPDATE comments SET organization_id = (SELECT id FROM tickets WHERE tickets.id = comments.ticket_id) WHERE organization_id IS NULL;
UPDATE ticket_history SET organization_id = (SELECT id FROM tickets WHERE tickets.id = ticket_history.ticket_id) WHERE organization_id IS NULL;

ALTER TABLE users MODIFY organization_id BIGINT NOT NULL;
ALTER TABLE tickets MODIFY organization_id BIGINT NOT NULL;
ALTER TABLE comments MODIFY organization_id BIGINT NOT NULL;
ALTER TABLE ticket_history MODIFY organization_id BIGINT NOT NULL;

CREATE INDEX idx_users_organization ON users (organization_id);
CREATE INDEX idx_tickets_organization ON tickets (organization_id);
CREATE INDEX idx_comments_organization ON comments (organization_id);
CREATE INDEX idx_history_organization ON ticket_history (organization_id);
CREATE UNIQUE INDEX uk_users_id_organization ON users (id, organization_id);
CREATE UNIQUE INDEX uk_tickets_id_organization ON tickets (id, organization_id);

ALTER TABLE users
  ADD CONSTRAINT fk_users_organization FOREIGN KEY (organization_id) REFERENCES organizations (id);
ALTER TABLE tickets
  ADD CONSTRAINT fk_tickets_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
  ADD CONSTRAINT fk_tickets_creator_same_org FOREIGN KEY (creator_id, organization_id) REFERENCES users (id, organization_id),
  ADD CONSTRAINT fk_tickets_agent_same_org FOREIGN KEY (agent_id, organization_id) REFERENCES users (id, organization_id);
ALTER TABLE comments
  ADD CONSTRAINT fk_comments_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
  ADD CONSTRAINT fk_comments_ticket_same_org FOREIGN KEY (ticket_id, organization_id) REFERENCES tickets (id, organization_id),
  ADD CONSTRAINT fk_comments_author_same_org FOREIGN KEY (author_id, organization_id) REFERENCES users (id, organization_id);
ALTER TABLE ticket_history
  ADD CONSTRAINT fk_history_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
  ADD CONSTRAINT fk_history_ticket_same_org FOREIGN KEY (ticket_id, organization_id) REFERENCES tickets (id, organization_id),
  ADD CONSTRAINT fk_history_actor_same_org FOREIGN KEY (actor_id, organization_id) REFERENCES users (id, organization_id);
