# Running Grafeo locally

Use Docker Engine with Compose v2 or newer. Docker selects the host architecture.
Run the commands below from `docker/`. The database, API and web ports bind to
loopback only. Stop one stack before starting another because the ports are shared.

## First run

Create the local files once. Both are ignored by Git. Keep the generated key
between runs. Use only local credentials. Compose reads the whole configuration,
so even a database-only run needs the key.

```sh
cp -n .env.example .env
cp -n config.js.example config.js
```

For a new `.env`, replace the empty `JWT_SECRET=` line with the output of:

```sh
printf 'JWT_SECRET=%s\n' "$(openssl rand -base64 32)"
```

After saving the line in `.env`, run `docker compose config -q`.

The server loads `${environment}.properties` from its classpath. This checkout
uses `local-postgres`, which reads JDBC credentials from the PostgreSQL settings
and updates the schema on startup. Set `GRAFEO_SERVER_PROFILE` for images with a
different configuration. Demo sign-in requires a local `RECAPTCHA_SECRET` and
`localhost` allowed for the frontend site key. Without it demo sign-in returns 503.

## Database only

```sh
./docker_start.sh -d --wait
docker compose exec -T postgres-18 sh -c 'pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
docker compose down
```

Connect on `localhost:5432` with the database name and credentials in `.env`.
PostgreSQL 18 stores data under `/var/lib/postgresql` in a named volume. The
initial credentials apply only to an empty volume. Use a separate project for
a fresh database. Do not reuse a PostgreSQL 10 data directory with PostgreSQL 18.

## Service profiles

Without profiles, Compose starts only PostgreSQL. Enable `server`, `web`, or
both as needed:

```sh
docker compose --profile server up -d
docker compose --profile web up -d
docker compose --profile server --profile web up -d
```

The profiles are independent: `web` does not start `server`. Naming a service
explicitly on the command line also activates that service regardless of its
profile. The `docker_start.sh` wrapper accepts `up` options, so set
`COMPOSE_PROFILES=server,web` when using it to start the full stack. Use the
same profiles with `docker compose down` to stop all services in that stack.

## Published images

Both images default to `master.latest`. Pull them when you start the stack so
Docker uses the latest published build of `master`, even if the tag is cached.
Leave `GRAFEO_SERVER_VERSION` and `GRAFEO_WEB_VERSION` at their defaults in `.env`.

```sh
export COMPOSE_PROJECT_NAME=grafeo-published
docker compose --profile server --profile web config -q
COMPOSE_PROFILES=server,web ./docker_start.sh -d --pull always --wait --wait-timeout 180
```

To reproduce a specific release, set both image tags explicitly. If a web image
listens on a port other than 8080, set `GRAFEO_WEB_CONTAINER_PORT` to match.

## Current checkout

After checking and stopping the previous stack, build both images with local tags:

```sh
export COMPOSE_PROJECT_NAME=grafeo-checkout
export GRAFEO_SERVER_VERSION=local-checkout GRAFEO_WEB_VERSION=local-checkout
export GRAFEO_WEB_CONTAINER_PORT=8080 GRAFEO_SERVER_PROFILE=local-postgres
docker build -t valaz/grafeo-server:local-checkout ../grafeo-server
docker build -t valaz/grafeo-web:local-checkout ../grafeo-web
docker compose --profile server --profile web config -q
COMPOSE_PROFILES=server,web ./docker_start.sh -d --pull never --wait --wait-timeout 180
```

## Check and stop each stack

```sh
docker compose ps
curl -fsS --retry 15 --retry-all-errors --retry-delay 2 http://localhost:8190/api/common/ga
curl -fsS http://localhost:8180/ -o /dev/null
curl -fsS http://localhost:8180/config.js
```

Open http://localhost:8180 and check that `config.js` points to
`http://localhost:8190`. For startup errors use `docker compose logs --tail 80`.
Run `docker compose --profile server --profile web down` before changing the project name. Each project retains
its own database volume. Use a new project name for a clean comparison. Start a
fresh shell to return to the defaults in `.env`.
