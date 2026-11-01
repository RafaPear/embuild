# Embuild CLI

Embuild manages C projects, modules, profiles, dependencies, and generated
Makefiles. Run commands from a directory containing `embuild.toml`, or select
another project with `--path`.

```text
embuild [global options] <command> [command options] [arguments]
```

Use the project-local wrapper when one has been generated:

```bash
./embuild <command>
```

Use `--help` on the CLI or any command for the complete option list.

## Global options

| Option | Description |
| --- | --- |
| `-p`, `--path <path>` | Use a project directory or `embuild.toml` path |
| `-d`, `--debug` | Enable verbose output |
| `-h`, `--help` | Show help |

```bash
./embuild --path ../other-project summary
./embuild -d check
```

## Project lifecycle

### `init`

Create a project interactively:

```bash
embuild init PROJECT_NAME
```

### `regen`

Regenerate project files after changing `embuild.toml`:

```bash
./embuild regen --regen-all
./embuild regen --regen-project
./embuild regen --regen-makefiles
./embuild regen --regen-wrapper
```

Running `regen` without options opens an interactive selector.

## Project inspection

### `summary`

Show project or module information:

```bash
./embuild summary
./embuild summary --module MODULE
./embuild summary --json
./embuild summary -D NAME=value
```

### `targets`

Show project-root targets:

```bash
./embuild targets --root
./embuild targets --root --json
```

Show targets and parameters from a module:

```bash
./embuild targets --module MODULE
./embuild targets --module MODULE --json
```

Without `--root` or `--module`, Embuild asks which module to inspect.

### `check`

Validate variables, modules, dependency graphs, generated-file references, and
target definitions:

```bash
./embuild check
```

## Project files

The `files` array in `embuild.toml` supports both generated files and
references to existing files. A generated file provides `content`:

```toml
[[files]]
path = "generated/config.h"
content = "#define FEATURE_ENABLED 1"
```

Add `name` to expose a file's project-relative path as a validated project
variable:

```toml
[[files]]
name = "LINKER_SCRIPT"
path = "firmware/linker.ld"
```

The variable can then be referenced as `${LINKER_SCRIPT}`. Embuild verifies
that the referenced file exists before using it.

An existing file is validated without being overwritten when `content` is
omitted. Variables are expanded in the path:

```toml
[[files]]
path = "${CONFIG_PATH}"
```

Run `check` or a regeneration command to verify referenced files. Module files
use the same syntax under a module:

```toml
[[applications.app.files]]
path = "generated/config.h"
content = "#define APP_NAME \"app\""
```

Module file paths are relative to that module and cannot escape its directory.

## API documentation

Projects can optionally generate API documentation with Doxygen. Add a
`[doxygen]` section to `embuild.toml`:

```toml
[doxygen]
executable = "doxygen"
output_dir = "docs/api"
recursive = true
```

Embuild automatically uses every module directory as a Doxygen input. Use
`input` only for additional project paths. Regeneration writes a root-level
`Doxyfile` with HTML output enabled and LaTeX output disabled.

Projects can add a target to open the generated HTML documentation in the
default browser:

```toml
[targets.docs-open]
dependencies = [ "docs" ]
commands = [ "open docs/api/html/index.html" ]
description = "Open the generated API documentation in the default browser."
usage = "embuild run --root docs-open"
```

Use the platform-specific browser command for the project (`open` on macOS,
`xdg-open` on Linux, or `start` on Windows).

`input` accepts one path or an array of paths. Paths and `output_dir` are
relative to the project root and support project variable references.

The `[doxygen]` section is optional. If it is present, `executable` must not be
blank and at least one input path is required.

## Building and running targets

### `run`

Run a target from the project-root Makefile:

```bash
./embuild run --root --target build
./embuild run --root --target clean
```

The target may also be positional:

```bash
./embuild run --root build
```

Run a module target:

```bash
./embuild run --module MODULE --target build
```

Select an application for one invocation and override variables temporarily:

```bash
./embuild run --root --target build --app APPLICATION
./embuild run --root --target build -D NAME=value
```

Debug deployment mode is available to projects that define the corresponding
targets:

```bash
./embuild run --app APPLICATION --debug
./embuild run --root --target debug --app APPLICATION
```

## Profiles

List or interactively select profiles:

```bash
./embuild profile
```

Select a profile explicitly:

```bash
./embuild profile --select PROFILE
```

Select `None` in the interactive selector to clear the active profile.

Create a profile with space-separated `NAME=value` entries:

```bash
./embuild profile PROFILE --variables "APP=apps/demo CFLAGS=-O2"
```

## Module management

Open the interactive module manager:

```bash
./embuild module
```

Add a module non-interactively:

```bash
./embuild module --add PATH \
  --type library \
  --compiler gcc \
  --dependencies "LIBRARY_NAME"
```

Use `--type application` for an application module. Remove a module with:

```bash
./embuild module --remove MODULE
```

Removal deletes the module directory, updates generated files, and removes
profiles associated with an application module. A module cannot be removed
while another module depends on it.

Use `--multiple` with the interactive manager to perform multiple operations.

## Custom targets

Manage project-root or module-specific Make targets interactively:

```bash
./embuild target
```

Add or remove a project target non-interactively:

```bash
./embuild target --add TARGET \
  --dependencies "build" \
  --commands 'make build'
./embuild target --remove TARGET
```

Commands are separated with semicolons; target dependencies are separated with
spaces.

## Dependency maintenance

Remove unused static-library modules:

```bash
./embuild optimize
./embuild optimize --yes
```

Centralize repeated compiler, CFLAGS, or linker settings:

```bash
./embuild refactor --duplicates
./embuild refactor --compiler arm-none-eabi-gcc
./embuild refactor --compiler clang --no-adopt
```

Use `--yes` with commands that offer confirmation prompts.

## Typical workflow

```bash
./embuild summary
./embuild check
./embuild targets --root
./embuild profile --select PROFILE
./embuild regen --regen-all
./embuild run --root --target build
```
