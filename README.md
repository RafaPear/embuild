# Embuild

Embuild is a command-line build system for C projects. It uses an `embuild.toml` project file to describe project variables, build profiles, static libraries, applications, dependencies, and custom targets. From that configuration, Embuild validates the project and generates Makefiles for its root and modules.

## Motivation

Embuild was developed as part of the Embedded Systems course in the fifth semester at ISEL to meet a need I had. It began as a way to replace the build workflow used with [MCUXpresso IDE](https://www.nxp.com/design/design-center/software/development-software/mcuxpresso-software-and-tools-%3AMCUXPRESSO) for C projects targeting embedded systems. The goal is to describe a project as reusable modules, applications, and dependencies, then build it through generated Makefiles. Embuild is designed for this specific modular embedded C workflow. It may not suit everyone's needs and is not intended to be a general-purpose build system.

## Features

- Configure applications and reusable static-library modules in one TOML file.
- Declare module dependencies and build profiles.
- Generate project-root and per-module Makefiles.
- Add custom Make targets at project or module level.
- Validate project configuration and inspect modules and targets from the CLI.
- Optionally generate Doxygen configuration and a `compile_commands.json` compilation database.
- Use interactive commands to manage modules, targets, and profiles.

## Requirements

- Java Development Kit (JDK) 24. The Gradle build uses the Java 24 toolchain.
- GNU Make to build projects using the generated Makefiles.
- A C compiler and any other tools required by your project (for example, an embedded cross-compiler or Doxygen).

The Gradle wrapper downloads the configured Gradle distribution. No separate Gradle installation is needed.

## Build and run Embuild

Use Gradle's `installDist` task to build a runnable distribution in `build/install/embuild/`:

```sh
./gradlew installDist
```

Run the installed CLI:

```sh
./build/install/embuild/bin/embuild --help
```

Or use the repository helper, which builds the distribution before starting Embuild:

```sh
./embuild --help
```

On Windows, use `gradlew.bat installDist` and run `build\install\embuild\bin\embuild.bat`. After `embuild regen --regen-wrapper` in a project, use the generated local launcher with `embuild.bat <command>`.

## Quick start

Create a project interactively:

```sh
./embuild init my-firmware
```

From the directory containing the generated `embuild.toml`, inspect and validate the project, then regenerate its build files:

```sh
./embuild summary
./embuild check
./embuild regen --regen-all
```

Build a configured project-root target:

```sh
./embuild run --root build
```

Project build targets ultimately run through GNU Make and require the compiler and tools configured for that project.

## Documentation

- [CLI guide](docs/CLI.md): commands, options, and common workflows.
- [Configuration reference](docs/EMBUILD_TOML.md): `embuild.toml` fields, variables, profiles, modules, files, and targets.
- [Contributing guide](CONTRIBUTING.md): local development and contribution workflow.

## Development

Compile the application with:

```sh
./gradlew build
```

Run the CLI directly through Gradle:

```sh
./gradlew run --args="--help"
```

## Project status

Embuild is under active development. The Gradle project currently uses version `0.1.0`; packaged releases and compatibility guarantees should be documented when they are established.

## License

No license is currently specified in this repository. Until a license is added, do not assume the source is available for reuse under an open-source license.
