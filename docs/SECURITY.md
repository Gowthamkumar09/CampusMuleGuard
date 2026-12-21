# Security

- **Input validation:** strict schema, identifier allowlist regex, amount caps,
  row caps, direction enum. Malformed rows are rejected, never guessed.
- **Pseudonymisation:** reports carry `acct_<sha256-prefix>` identifiers only.
  Raw account IDs never appear in generated reports. Use a secret salt in
  production; the demo salt is public and must be replaced.
- **No secrets in repo:** no keys, tokens, or credentials anywhere. `.env`
  is git-ignored.
- **Zero third-party dependencies** in Java core and Python service (stdlib
  only) — nothing to compromise upstream.
- **No network calls.** The engine analyses data it is given; it does not
  scrape banks, UPI apps, or third-party services.
- **Safe failure:** invalid input raises an error; it never silently scores
  an account GREEN.

## Reporting a vulnerability
Open a GitHub issue with the `security` label. Do not include real account
data in any report.
