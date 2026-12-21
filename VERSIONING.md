# Versioning policy

Programmable Robot follows **Semantic Versioning (SemVer)** with the format:

`MAJOR.MINOR.PATCH`

The current development line is **3.9.0**, on branch `v3.9.0`. The version is defined in one place: `mod_version` in `gradle.properties`.

## Current development line

The current branch is `v3.9.0` and targets Minecraft 26.4, Fabric Loader 0.20.1+, Fabric API 0.169.4+26.4 and Java 25. It remains an unreleased development build until the in-game acceptance matrix in [docs/robos/release-validation.md](docs/robos/release-validation.md) passes and the matching version tag is intentionally published. A green GitHub Actions run or uploaded JAR artifact is not, by itself, a release.

## What each number means

### MAJOR — incompatible changes

Increase MAJOR when a change breaks an existing contract and cannot be handled transparently with a safe migration.

Examples:
- An incompatible RobOS Flow file format or program-storage change without automatic migration.
- Removing or changing a public RobotApi method or MCP tool in a way that breaks existing programs/clients.
- Changing permissions, configuration or execution semantics incompatibly.

When MAJOR increases, reset MINOR and PATCH to zero.

### MINOR — backward-compatible features

Increase MINOR when adding capabilities while preserving existing programs, saved workflows, configuration and integrations.

Examples:
- New Flow nodes or RobotApi capabilities.
- New RobOS apps, event triggers, templates or MCP tools.
- Optional configuration properties with safe defaults.

When MINOR increases, reset PATCH to zero.

### PATCH — compatible fixes and polish

Increase PATCH for fixes and improvements that do not add a new public capability or break existing behaviour.

Examples:
- Bug fixes, security fixes, performance improvements and UI polish.
- Documentation corrections and test coverage changes.
- Internal refactoring that preserves public behaviour.

## Release and branch convention

- Development branches for a version use `vMAJOR.MINOR.PATCH`, for example `v3.0.0`.
- The exact project version in `gradle.properties` is `MAJOR.MINOR.PATCH`; Minecraft compatibility remains in the separate `minecraft_version` property.
- A release is published only when a matching Git tag is pushed: `v3.9.0` must match `mod_version=3.9.0`.
- The GitHub Actions build workflow runs on `main`, version branches (`v*`), pull requests and version tags. It names the JAR artifact with both the mod version and Minecraft target.
- A version is not considered released merely because its branch exists or its Gradle version has changed. It becomes a release when the matching tag is published and the release workflow succeeds.

## Examples of the next increments

| Change | New version |
|---|---:|
| Fix a bug in version 3.8.1 | `3.8.2` |
| Add a backward-compatible feature to 3.8.1 | `3.9.0` |
| Make an incompatible storage/API change | `4.0.0` |

Every improvement must be classified before it is committed. Update `mod_version`, this changelog and the version branch/tag when the increment changes. Never reuse an already published version number.

## Development checklist

1. Start from the current version branch.
2. Classify the planned change as MAJOR, MINOR or PATCH using the rules above.
3. Update `gradle.properties` to the next version before preparing its release.
4. Add a dated or `Unreleased` entry to `CHANGELOG.md`.
5. Update the roadmap and implementation documentation.
6. Run the full GitHub Actions workflow.
7. Publish the matching `vX.Y.Z` tag only after review and acceptance testing. Do not create tags or releases automatically.
