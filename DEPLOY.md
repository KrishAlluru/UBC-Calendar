# Deploying

Every push to `main` runs the tests, builds one Docker image (Vue app bundled
into the Javalin server), and pushes it to GHCR as
`ghcr.io/cpen-221-2026/cpen-221-2026-project-group-1:latest`. On the homelab,
Watchtower pulls the new image within 5 minutes and restarts the app.
Cloudflare Tunnel makes it public over HTTPS without opening router ports.

```
push to main -> GitHub Actions -> GHCR -> Watchtower (homelab) -> app -> cloudflared -> your domain
```

## Local development

```sh
./gradlew :server:run        # API on http://localhost:7070
cd web && npm install && npm run dev   # Vue on http://localhost:5173, /api proxied to :7070
```

To try the production image locally: `docker build -t gdaay . && docker run -p 7070:7070 gdaay`.

## 1. GitHub: branch protection

Settings → Branches → Add rule for `main`:

- Require a pull request before merging (1 approval).
- Require status checks to pass: `test` and `docker` (they show up after CI
  has run on one PR).
- Do not allow bypassing the above settings.

## 2. Cloudflare: domain and tunnel

1. Add the domain to Cloudflare (Websites → Add a site, free plan) and switch
   the registrar's nameservers to the two Cloudflare gives you.
2. Zero Trust → Networks → Tunnels → Create a tunnel → Cloudflared. Name it,
   then copy the token from the install command (the long string after
   `--token`).
3. In the tunnel's Public Hostname tab, add your domain (or a subdomain) with
   service `HTTP` and URL `app:7070`. Cloudflare creates the DNS record.

## 3. Homelab

Needs Docker with the compose plugin.

1. Log in to GHCR so Watchtower can pull. Create a GitHub classic token with
   only `read:packages`, then:
   ```sh
   echo <token> | docker login ghcr.io -u <github-username> --password-stdin
   ```
   This writes `~/.docker/config.json`, which Watchtower mounts. (If the
   package is made public under the org's Packages settings, this step is
   optional, but the file must still exist: `docker login` creates it.)
2. Copy `docker-compose.yml` to a folder on the homelab and create a `.env`
   next to it (never commit this):
   ```
   CLOUDFLARE_TUNNEL_TOKEN=<token from step 2.2>
   ```
3. Start it: `docker compose up -d`. Check with `docker compose logs -f`.

The SQLite database lives in the `sqlite-data` volume at `/data/app.db`
(`DB_PATH` in the container), so it survives image updates.

Notes:

- The image is built for `linux/amd64`. If the homelab is ARM (e.g. a
  Raspberry Pi), add `platforms: linux/amd64,linux/arm64` to the
  `build-push-action` step in `.github/workflows/deploy.yml`.
- `DOCKER_API_VERSION: "1.44"` on Watchtower is needed for Docker 29+.
- To roll back, pin `image:` to a specific commit SHA tag and run
  `docker compose up -d`.
