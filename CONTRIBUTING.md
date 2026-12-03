# Contributing to VibeDock

Thank you for considering a contribution. VibeDock is maintained as a hobby project; constructive, focused contributions are welcome.

## Before opening an issue or pull request

- Search existing issues and documentation first. Explain the problem, the VibeDock version and the affected server or board.
- Do not publish security vulnerabilities. Follow [SECURITY.md](SECURITY.md) instead.
- Do not attach provider tokens, `.env` files, login caches, the runtime data directory, device backups or personal usage data. Redact logs and screenshots.
- Changes to user-visible behaviour must update the relevant manual, reference document and README.

## Development

The repository has a Spring Boot server in `vibedock-server/` and PlatformIO firmware in `vibedock-client/`. Read [AGENTS.md](AGENTS.md) for the local setup, project layout and the build/test commands. The automated checks are described in [BUILD-AND-TEST.md](docs/development/BUILD-AND-TEST.md).

Please keep pull requests small, explain the user-visible effect and add or update tests when behaviour changes. Do not flash hardware, overwrite device backups or make network changes merely to test a contribution. English is the project language for code, issues and documentation.

## Rights and licensing

Submit only work you are entitled to contribute. By submitting a pull request, you license your contribution under the repository's [Apache License 2.0](LICENSE). Do not contribute manufacturer firmware, device backups, provider credentials, copied proprietary artwork or material whose redistribution is not permitted.

## Code of conduct

Be respectful and constructive. Harassment, discrimination and personal attacks have no place in project discussions. The maintainer may remove content or contributions that do not follow these expectations.
