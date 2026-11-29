-- Identidade central: e-mail único no sistema todo, usado pelo login.
CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(50) NOT NULL,
    CONSTRAINT uk_users_email UNIQUE (email)
);

-- Associados existentes viram users (reaproveitando o id).
-- Admin criado antigamente como associado (type = 'ADMIN') vira user com role ADMIN.
INSERT INTO users (id, email, password_hash, role)
SELECT id, email, password, CASE WHEN type = 'ADMIN' THEN 'ADMIN' ELSE 'ASSOCIATE' END
FROM associates;

-- Admins da antiga admin_users também viram users (role ADMIN), sem duplicar e-mail.
INSERT INTO users (id, email, password_hash, role)
SELECT id, email, password, 'ADMIN' FROM admin_users
WHERE email NOT IN (SELECT email FROM users);
DROP TABLE admin_users;

-- Admin não é associado: remove o registro legado em associates.
DELETE FROM associates WHERE type = 'ADMIN';

ALTER TABLE associates ADD COLUMN user_id UUID;
UPDATE associates SET user_id = id;
ALTER TABLE associates
    ALTER COLUMN user_id SET NOT NULL,
    ADD CONSTRAINT uk_associates_user UNIQUE (user_id),
    ADD CONSTRAINT fk_associates_user FOREIGN KEY (user_id) REFERENCES users (id),
    DROP COLUMN email,
    DROP COLUMN password;
