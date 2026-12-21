# Address Book

Address Book is a small web application for managing residential addresses. It pairs a React interface with a JSON REST API. Each record links a name to one permanent or temporary address. The same name can appear in multiple records.

Search by name or address, filter by address type, and browse results ten at a time. Administrators can also create accounts, change roles, reset passwords, and disable access.

[Quick start](#quick-start) · [Permissions](#permissions) · [REST API](#rest-api) · [Testing](#testing) · [Project structure](#project-structure)

## Quick start

Install Git and Docker Desktop or Docker Engine with Compose v2. Docker builds the React frontend and the Java application from source. The first build needs internet access.

### 1. Clone the repository

```bash
git clone https://github.com/hirdil/address.git
cd address
```

### 2. Create local credentials

For a fresh installation, run this in Bash with OpenSSL. It generates two independent passwords and refuses to overwrite an existing `.env` file.

```bash
(
  set -eC
  umask 077
  admin=$(openssl rand -hex 24)
  db=$(openssl rand -hex 24)
  printf 'ADMIN_PASSWORD=%s\nDB_PASSWORD=%s\n' "$admin" "$db" > .env
)
```

Alternatively, create `.env` beside [compose.yaml](compose.yaml) with one `KEY=value` per line. Keep it private.

| Variable | Purpose |
| --- | --- |
| `ADMIN_PASSWORD` | Required by Compose. Sets the initial password for `admin` when the accounts table is empty. Use at least 12 characters and at most 72 UTF-8 bytes. |
| `DB_PASSWORD` | PostgreSQL password. Set a unique value before first startup to avoid the built-in demo default. |
| `PORT` | Optional host port. Defaults to `8080`. Set `PORT=8090` if 8080 is busy. |
| `DB_NAME`, `DB_USER` | Both default to `addressbook`. For an existing volume, set these to the original database and role names before starting. |

### 3. Start the application

```bash
docker compose up -d --build
docker compose logs -f app
```

Once the log shows `Started Application`, press Ctrl+C to leave the log viewer. Open [localhost:8080](http://localhost:8080) and sign in as **admin** with the `ADMIN_PASSWORD` from your local file. If you changed `PORT`, use that port in the URL.

The registry starts empty. Select **Add address** to add an address, **Save** to save, or **Users** to manage accounts.

### Stop and restart

```bash
docker compose down
docker compose up -d
```

PostgreSQL stores records and accounts in a named volume. Keep the same Compose project name and database credentials when upgrading. Run `docker compose up -d --build` after source changes.

> [!WARNING]
> `docker compose down -v` deletes the database volume. Back up your data before removing volumes or applying migrations.

Changing `.env` does not reset existing passwords. Change account passwords in **Users**. If you rotate the PostgreSQL password, update the database role and the Compose configuration together.

### Upgrading from an earlier release

Before starting with an existing volume, set `DB_NAME` and `DB_USER` to the values used when you created it. The V3 migration converts existing address types to English and widens postal codes. Update clients to use `X-Client: addressbook` and send `Permanent` or `Temporary` for `kind`. Rebuild both the web interface and the API together.

## Permissions

All signed-in users can read every address. Roles control which changes they can make.

| Action | VIEWER | USER | ADMIN |
| --- | :---: | :---: | :---: |
| List, search, and view addresses | ✓ | ✓ | ✓ |
| Create and edit addresses | | ✓ | ✓ |
| Delete addresses | | | ✓ |
| List, create, and update accounts | | | ✓ |

## REST API

The API and frontend share the same origin. Send JSON bodies with `Content-Type: application/json`. Protected endpoints require `Authorization: Bearer <token>`.

### Try the API

Run the following examples in the same Bash session with `curl` and `jq` installed. Adjust the port if necessary. The first command prompts for the application administrator password.

```bash
BASE=http://localhost:8080/api
read -rsp 'Admin password: ' PASSWORD
echo
TOKEN=$(
  printf '%s' "$PASSWORD" |
    jq -Rs '{username:"admin", password:.}' |
    curl -fsS "$BASE/auth/login" -H 'X-Client: addressbook' \
      -H 'Content-Type: application/json' --data-binary @- |
    jq -er '.token'
)
unset PASSWORD
```

Create a sample address. A successful request returns `201 Created`, the saved record with its generated `id`, and a `Location` header.

```bash
curl -i "$BASE/addresses" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"name":"Alex Example","zip":"SW1A 1AA","city":"London","street":"2 Example Square","kind":"Permanent"}'
```

Search for the new record.

```bash
curl -fsSG "$BASE/addresses" \
  -H "Authorization: Bearer $TOKEN" \
  --data-urlencode 'q=London' | jq
unset TOKEN
```

### Addresses

| Method | Path | Successful response |
| --- | --- | --- |
| GET | `/api/addresses` | `200` with an array, newest first. Optional `q` performs a case-insensitive substring search. |
| GET | `/api/addresses/{id}` | `200` with one record |
| POST | `/api/addresses` | `201` with the created record |
| PUT | `/api/addresses/{id}` | `200` with the updated record |
| DELETE | `/api/addresses/{id}` | `204` with no body |

POST and PUT require all five fields. The server validates the format but does not verify that a physical address exists.

| Field | Accepted value |
| --- | --- |
| `name` | Nonblank, up to 120 characters |
| `zip` | Postal code of 1–20 ASCII letters, digits, spaces or hyphens, beginning with a letter or digit. Leading zeros are preserved. |
| `city` | Nonblank, up to 100 characters |
| `street` | Street, house number, and optional unit, up to 180 characters |
| `kind` | `Permanent` or `Temporary`. Use these case-sensitive values for requests and responses. |

### Authentication and accounts

Send `X-Client: addressbook` on all three authentication requests. Clients that need refresh or logout must retain the latest `refresh` cookie.

| Method | Path | Behavior |
| --- | --- | --- |
| POST | `/api/auth/login` | Accepts `username` and `password`. Returns `username`, `role`, `token`, and `expires`, and sets an HttpOnly, SameSite=Strict cookie. |
| POST | `/api/auth/refresh` | Rotates the cookie and access token. The previous pair becomes invalid. |
| POST | `/api/auth/logout` | Revokes the session identified by the cookie and clears it. |
| GET | `/api/users` | Lists usernames, roles, and enabled status. |
| POST | `/api/users` | Creates an account with `username`, `password`, `role`, and boolean `enabled`. |
| PUT | `/api/users/{name}` | Updates the named account and revokes its sessions. An empty password preserves the current password. |

Usernames accept 3–40 lowercase ASCII letters, digits, dots, underscores, or hyphens. The built-in admin account cannot be disabled or demoted.

Access JWTs last up to **5 minutes**. The session ends **30 minutes after login**, even after refresh. The `expires` field is the session deadline in Unix milliseconds. The React client keeps its token in memory, so reloading the page requires signing in again.

Common responses include `400` for invalid input, `401` for missing or expired credentials, `403` for insufficient permissions, `404` for a missing record, and `409` for a duplicate username.

## Testing

### REST tests without a database

With JDK 21 and Maven 3.9 installed, run from the repository root:

```bash
mvn -f api/pom.xml test
```

[RestEndpointsTest.java](api/src/test/java/com/addressbook/RestEndpointsTest.java) uses JUnit 5, `@WebMvcTest`, MockMvc, and Mockito. The tests exercise request validation, controller responses, security filters, role checks, and token rotation. All three repositories are mocked. No database, Docker daemon, or `.env` file is required.

### PostgreSQL integration check

Run [test.py](test.py) only against a disposable running instance. It uses Python 3's standard library and prompts for the admin password if `ADMIN_PASSWORD` is unset.

```bash
python3 test.py
```

The check writes real data. It removes its sample address and leaves two disabled test accounts. For a custom port, use `PORT=8090 python3 test.py`.

## Project structure

| Path | Responsibility |
| --- | --- |
| [web/](web/) | React 19 interface built with Vite |
| [api/pom.xml](api/pom.xml) | Java 21 and Spring Boot 3.5 Maven build |
| [api/src/main/java/com/addressbook/](api/src/main/java/com/addressbook/) | REST controllers, Spring Security, JPA entities, and repositories |
| [Database migrations](api/src/main/resources/db/migration/) | Flyway schema history for PostgreSQL 17 |
| [Dockerfile](Dockerfile) | Builds the UI, packages it into the Spring Boot JAR, and runs Java as a non-root user |
| [compose.yaml](compose.yaml) | Application and PostgreSQL services, database health check, and persistent storage |

Spring Data JPA uses Hibernate to access PostgreSQL. Flyway applies migrations on startup, then Hibernate validates the schema. Add a new versioned migration for schema changes and leave previously applied migrations intact.

## Security and privacy

The default configuration binds the application to loopback and keeps PostgreSQL inside the Compose network. Passwords are hashed with BCrypt. The application generates a new JWT signing key on startup, invalidating previously issued access tokens.

Use fictional data for evaluation. Before handling personal records, review who may read all addresses, configure HTTPS and secure cookies, rate-limit login attempts, protect secrets and audit logs, and test backup restoration.
