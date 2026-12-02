CREATE TABLE admin_setup_state (
  id INT NOT NULL PRIMARY KEY,
  completed BOOLEAN NOT NULL
);

INSERT INTO admin_setup_state (id, completed)
SELECT 1, EXISTS(SELECT 1 FROM users WHERE role = 'ADMIN');
