# Embuild CLI guide

Embuild reads an `embuild.toml` project, validates its configuration, writes a project-root Makefile and module Makefiles, and runs their targets. This guide describes the commands currently available in the CLI. For the configuration file itself, see the [TOML reference](EMBUILD_TOML.md).

## Invocation

Run commands from the project directory, or from one of its subdirectories. Embuild searches the current directory and its parents for `embuild.toml`.

```text
embuild [global options] <command> [command options] [arguments]
```

If the project-local launcher has been generated, use it from the project root:

```sh
./embuild <command>
```

The launcher uses the bundled Embuild distribution in `wrapper/`. From the Embuild source checkout, build that distribution first with `./gradlew installDist` and run the installed CLI at `build/install/embuild/bin/embuild`.

To invoke `embuild` as a normal command from anywhere, add the Gradle distribution's `bin` directory to `PATH`. From the project source directory, this adds it for the current shell session:

```sh
./gradlew installDist
export PATH="$PWD/build/install/embuild/bin:$PATH"
embuild --help
```

To keep it available in new shell sessions, add an equivalent `export PATH="/absolute/path/to/embuild/build/install/embuild/bin:$PATH"` line to your shell startup file (for example, `~/.zshrc` or `~/.bashrc`). Re-run `./gradlew installDist` after changing the Embuild source to refresh the installed distribution. The project-local `./embuild` launcher is separate: it uses the distribution copied into that project by `regen --regen-wrapper`.

In PowerShell, the equivalent for the current session is:

```powershell
./gradlew.bat installDist
$env:Path = "$((Get-Location).Path)\build\install\embuild\bin;$env:Path"
embuild.bat --help
```

After running `embuild regen --regen-wrapper` in an Embuild project, Windows users can run the generated project-local launcher with `.\embuild.bat <command>`. It delegates to the bundled `wrapper\bin\embuild.bat` distribution.

Use help to see the options available in the installed version:

```sh
./embuild --help
./embuild run --help
```

## Global options

| Option | Meaning |
| --- | --- |
| `-p`, `--path <path>` | Find a project using a directory path or an `embuild.toml` file path. |
| `-d`, `--debug` | Print diagnostic output from Embuild. This is not a firmware debug-build option. Configure debug build or deployment settings in a profile. |
| `-h`, `--help` | Show help. |

Use the long `--path` spelling when selecting another project; `run` also uses `-p` as an alias for `--profile`:

```sh
./embuild --path ../sensor-firmware summary
./embuild --debug check
```

## Project setup and regeneration

### `init`

Create a project configuration in the current directory. The command asks for a project name, optionally lets you add modules, then generates the configuration, Makefiles, and local launcher.

```sh
./embuild init sensor-firmware
```

The current initializer can add modules interactively. Further configuration, including variables, targets, and tooling options, is edited in `embuild.toml`.

### `regen`

Regenerate project artifacts after changing `embuild.toml` or managing modules and targets. With no flags, `regen` opens a selector.

| Option | Meaning |
| --- | --- |
| `--regen-project`, `-p` | Validate and store the project configuration, and ensure application profiles exist. |
| `--regen-makefiles`, `-m` | Generate the root and module Makefiles and configured generated outputs. |
| `--regen-wrapper`, `-w` | Refresh the local `wrapper/` distribution and `./embuild` launcher. |
| `--regen-all`, `-a` | Run all regeneration steps. |

```sh
./embuild regen --regen-project
./embuild regen --regen-makefiles
./embuild regen --regen-wrapper
./embuild regen --regen-all
```

`run` regenerates the Makefiles before invoking Make. After editing configuration by hand, `regen --regen-all` is the convenient way to validate and refresh all generated artifacts.

## Inspecting a project

### `summary`

Show the project overview, modules, dependency graph, compiler flags, profiles, variables, targets, and managed files. In a terminal, navigate the overview pages with the arrow keys.

```sh
./embuild summary
./embuild summary --module drivers
./embuild summary --json
./embuild summary --define CC=clang
```

`--module`/`-m` restricts the summary to a module. `--json`/`-j` writes machine-readable output. Repeat `-D`/`--define NAME=value` to temporarily apply project variable overrides for this summary; these do not change `embuild.toml`.

### `targets`

List root targets or inspect targets and documented parameters in a module Makefile:

```sh
./embuild targets --root
./embuild targets --root --json
./embuild targets --module drivers
./embuild targets --module drivers --json
```

Without `--root` or `--module`/`-m`, Embuild asks which module to inspect. Module target names, descriptions, usage, and parameter documentation are read from generated Makefile metadata. Configure this metadata in `embuild.toml`, then run `regen --regen-makefiles` to refresh it.

### `check`

Validate project variables and references, module definitions and dependencies, target graphs, file references, and optional tool configuration:

```sh
./embuild check
```

## Running Make targets

### Target selection

The command syntax is:

```text
embuild run [options] [target]
```

Targets are positional arguments; there is no `--target` option. If a target is supplied without `--module`, Embuild runs it using the project-root Makefile. Use `--root` to make that choice explicit. Use `--module <name>` to run a documented target in a module Makefile. With no options, projects that contain applications start the root-target flow; projects without applications start the module-target flow.

```sh
./embuild run build                 # Root build target
./embuild run --root clean          # Root clean target
./embuild run --module drivers build
./embuild run                       # Interactive target selection
```

With applications in the project, a root target may prompt for an application when its commands use `APP` and the active profile does not already select one. `--app <name>` pins an application. When `--app` is provided without a target, `run` uses the root `deploy` target.

### `run` options

| Option | Meaning |
| --- | --- |
| `--root`, `-r` | Run a root Makefile target. Cannot be combined with `--module`. |
| `--module <name>`, `-m <name>` | Run a target from one module Makefile. |
| `--app <name>`, `-a <name>` | Select an application for a root target; defaults the target to `deploy`. |
| `--profile <name>`, `-p <name>` | Use a profile for this invocation. Does not select it as the project's persistent active profile. |
| `-p` with no value, or `--profile` with no value | Keep the active profile already stored in `embuild.toml` and skip the profile prompt. `current` has the same effect. |
| `-D`, `--define NAME=value` | Override project variables for this invocation. May be repeated. Explicit definitions take precedence over profile values. |
| `--silent`, `-s` | Suppress Make's normal output while retaining errors. |

The short option `-p` is context-dependent: before the command it means global project `--path`; after `run` it means `--profile`.

### Profiles and application selection

`embuild profile --select <name>` changes the active profile in `embuild.toml`. Run `embuild run build -p` to build with whichever profile is currently active, without opening the profile selector:

```sh
./embuild profile --select board-a-debug  # Persist this profile as active
./embuild run build -p                    # Build using the active profile
```

You can also select a profile only for a single run:

```sh
./embuild run build --profile board-a-debug
./embuild run build -p board-a-debug -D CFLAGS=-O2
```

In the second example, the explicit `-D` value wins if the profile also defines `CFLAGS`. Other examples:

```sh
./embuild run build --app board-a
./embuild run deploy --profile board-a-debug
./embuild run deploy -D OPENOCD_GDB=
```

Build and deployment variations, including debug settings, are ordinary profile variables and custom targets. `--debug` is the global diagnostic flag; it does not select a debug profile.

### What `run` passes to Make

Embuild starts GNU Make in the project root or selected module directory. For root targets, it passes project variables needed by the selected target and its prerequisite chain as `NAME=value` command-line assignments. It also passes `APP` when an application is selected or resolved. For module targets, it passes all project variables, the active or explicitly selected profile variables, and then any `-D` overrides. This lets command-line settings override values in the Makefile.

For example, if a profile defines `APP=apps/board-a`, then `./embuild run build -p` selects that application for the generated root build target. The variables available in generated Makefiles and the implicit module variables are listed in the [configuration reference](EMBUILD_TOML.md#variables-and-make).

## Build profiles

The profile command interactively selects or clears the active profile, selects one by name, or creates a profile. Selecting with `--select` stores the selection in `embuild.toml`; creating a profile does not make it active.

```sh
./embuild profile
./embuild profile --select board-a
./embuild profile board-a-release --variables "APP=apps/board-a CFLAGS=-O2"
./embuild profile board-a-debug --variables "APP=apps/board-a OPENOCD_GDB="
```

Selecting `None` in the interactive selector clears the persistent active profile. Profile definitions use space-separated `NAME=value` entries; values containing spaces should be configured in TOML instead. To choose a profile for only one target, use `run --profile`, rather than changing the active profile.

## Managing modules

`module` has an interactive manager for adding a new module, registering an existing directory, duplicating, editing, or removing a module. `--multiple` repeats the interactive manager so you can perform several actions in one session.

```sh
./embuild module
./embuild module --multiple
```

Non-interactive add/remove options:

```sh
./embuild module --add drivers --type library --compiler arm-none-eabi-gcc
./embuild module --add apps/controller --type application --dependencies "drivers board_support"
./embuild module --remove drivers
```

`--type` accepts `library` (the default) or `application`. `--dependencies` is a space-separated list of static-library module names. The compiler defaults to the project's `CC` or `cc`; the chosen compiler is stored as the project `CC` and the new module refers to it. Module names are derived from their path's final component. Removing a module deletes its module directory and is rejected while another module depends on it; removing an application also removes its generated default profiles.

## Managing targets

The interactive `target` manager can add, edit, or remove project-root targets and module targets. The non-interactive `--add` and `--remove` options apply to project-root targets:

```sh
./embuild target
./embuild target --add flash --dependencies build \
  --commands 'openocd -c "program firmware.bin verify reset exit"' \
  --description "Program the connected board."
./embuild target --remove flash
```

`--dependencies` takes space-separated target names; use `module:target` for a project target that depends on a module target. `--commands` accepts semicolon-separated commands. `--description`/`-s` sets a description; the interactive manager also collects optional description and usage strings. For detailed target syntax, dependencies, descriptions, and TOML examples, see [Custom Make targets](EMBUILD_TOML.md#custom-make-targets).

## Dependency and compiler maintenance

### `optimize`

Remove static-library modules that are not referenced as dependencies by any application or other library. After confirmation, the command updates the configuration and Makefiles **and deletes each removed module's directory and contents**. Review the proposed cleanup and make a backup before continuing if those directories contain files you need.

```sh
./embuild optimize
./embuild optimize --yes
```

### `refactor`

Centralize repeated compiler and flags settings or set the project-level compiler:

```sh
./embuild refactor                       # Select/configure a project C compiler interactively
./embuild refactor --compiler clang      # Set CC and offer to update matching modules
./embuild refactor --compiler clang --yes
./embuild refactor --compiler clang --no-adopt  # Set CC without changing modules
./embuild refactor --duplicates          # Centralize repeated CC, CFLAGS, and LDFLAGS
./embuild refactor --duplicates --compiler clang --yes
```

`--duplicates` detects repeated compiler and flag definitions and replaces matching module definitions with project variable references. `--no-adopt` applies to `--compiler`; `--yes` skips the confirmation to adopt matching module compilers.

## Common workflows

### Initialize and build a project

```sh
./embuild init sensor-firmware
# Add libraries and applications in the interactive prompts, or edit embuild.toml.
./embuild check
./embuild regen --regen-all
./embuild targets --root
./embuild run build
```

### Select an application profile and keep using it

```sh
./embuild profile --select board-a
./embuild run build -p
./embuild run deploy -p
```

The active profile remains in `embuild.toml` until changed or cleared.

### Try another profile for one build

```sh
./embuild run build --profile board-a-debug
./embuild run build -p board-a-release -D CFLAGS=-O2
```

These commands do not change the profile saved in `embuild.toml`.

### Inspect a module target before running it

```sh
./embuild targets --module drivers
./embuild run --module drivers build
```

### Generate and open API documentation

With `[doxygen]` configured in `embuild.toml`:

```sh
./embuild regen --regen-makefiles
./embuild run docs
```

## Related documentation

- [Configuration reference](EMBUILD_TOML.md)
- [Documentation index](README.md)
