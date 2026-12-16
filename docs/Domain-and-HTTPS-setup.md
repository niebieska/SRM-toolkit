# Domain DNS and HTTPS setup for the VPS

Status: The operator reports that HTTPS is active on the VPS. The production
Caddyfile in this repository routes the current domains below. This document
records the deployed design and the checks to repeat after future changes; it
does not independently verify the live VPS or certificate-renewal state.

## Intended routing

Both public DNS names point to the VPS public IPv4 address. Caddy runs on the VPS
and routes requests by hostname:

- `zapisyreko.scj.pl` → Registration frontend
- `biuroreko.scj.pl` → Biuro frontend

TLS terminates at Caddy. Frontend Nginx continues to proxy browser API requests
to the appropriate backend over the private Docker network. Do not publish the
Spring APIs, MariaDB or MailHog as public host ports.

## DNS and certificate ownership

The domain administrator does not need to generate or send a certificate.
Caddy requests and renews individual certificates for the configured hostnames
through ACME when DNS points to the VPS and challenge traffic reaches Caddy.
Verify that:

1. `A` records for `zapisyreko.scj.pl` and `biuroreko.scj.pl` point to the VPS
   public IPv4 address.
2. No stale `AAAA` records exist unless they point to working public IPv6 on the
   VPS and that traffic reaches Caddy.
3. TCP 80/443 reach Caddy and outbound DNS/HTTPS access from Caddy to the ACME
   certificate authority is available.

Wildcard DNS records and DNS API tokens are not required for these two hostnames.
If wildcard issuance is chosen or neither ACME challenge port can reach Caddy,
DNS-01 requires a TXT challenge record or narrowly scoped DNS-provider API
credentials.

## Repository configuration

The production Caddyfile [Caddyfile.prod](../deploy/caddy/Caddyfile.prod) already
contains both hostnames without the `http://` prefix. The GCP TEST override
[Caddyfile](../deploy/caddy/Caddyfile) is a separate HTTP-only configuration and
is not used for the VPS HTTPS routes.

The production Compose configuration publishes TCP 80 and 443 on the web proxy.
Port 80 supports ACME HTTP validation and redirects; port 443 serves HTTPS and
can satisfy TLS-ALPN validation. Caddy's `/data` storage must remain persistent
and writable across container recreation.

Keep the browser API paths same-origin (`/api/...`). Do not publish backend ports
or add permissive CORS to work around routing. For HTTPS deployments, keep
`BIURO_MFA_COOKIE_SECURE=true`; `false` is only for local HTTP testing.

Caddy automatically requests and renews certificates when the site addresses
are domain names, DNS points to the server, and the challenge ports reach Caddy.
See [Caddy Automatic HTTPS](https://caddyserver.com/docs/automatic-https).

## Acceptance checks

- After a future deployment, confirm DNS records and certificate state for both
  names on the VPS.
- Confirm `http://` redirects to `https://` and browsers trust both certificates.
- Confirm Registration submission and Biuro login/API calls work over HTTPS.
- Confirm the Biuro trusted-device cookie has `Secure` and a trusted browser can
  skip MFA on a later login.
- Confirm only the proxy is reachable on public ports; APIs, database and
  MailHog remain private.
- Preserve Caddy's persistent `/data` volume and verify certificate renewal as
  part of ongoing VPS operations.

The separate HTTP-only GCP TEST configuration is not the VPS HTTPS deployment.
Do not use it for real personal data.
