CREATE TABLE accounts (
 username varchar(40) PRIMARY KEY,
 hash text NOT NULL,
 role text NOT NULL CHECK(role IN ('ADMIN','USER','VIEWER')),
 enabled boolean NOT NULL DEFAULT true
);
CREATE TABLE sessions (
 sid uuid PRIMARY KEY,
 username text NOT NULL REFERENCES accounts,
 digest text UNIQUE NOT NULL,
 expires timestamptz NOT NULL
);
CREATE INDEX session_owner ON sessions(username);
