# Contributing

Thanks for your interest in contributing to Embuild. This guide describes how to work with the source tree; project configuration and CLI behavior are documented in the [README](README.md), [CLI guide](docs/CLI.md), and [configuration reference](docs/EMBUILD_TOML.md).

## Prerequisites

- JDK 24
- Git
- GNU Make and a C compiler for trying generated project builds

The Gradle wrapper downloads the configured Gradle version, so a separate Gradle installation is not required.

## Set up the project

Clone the repository, enter its directory, and build the application:

```sh
git clone <repository-url>
cd embuild
./gradlew build
```

Run the CLI from the source tree with:

```sh
./gradlew run --args="--help"
```

## Make changes

- Keep changes focused and describe the user-visible behavior they affect.
- Update `docs/CLI.md` or `docs/EMBUILD_TOML.md` when command behavior or configuration changes.
- Do not edit generated project Makefiles as a substitute for changing the generator or project configuration.
- Avoid committing build outputs, IDE state, or machine-specific files.

## Verify changes

Build the project before submitting a change:

```sh
./gradlew build
```

For changes to generated project builds, also try the relevant Embuild command and generated Make target in a representative C project when practical.

## Submit a change

Open a pull request with a concise summary, the reason for the change, and the verification performed. Include examples or configuration snippets when they help explain a CLI or TOML behavior change.
