# `embuild.toml` configuration reference

`embuild.toml` is the source of truth for an Embuild project. It defines project variables, build profiles, static libraries, applications, custom Make targets, managed files, and optional tooling integrations. Embuild uses it to validate the project and generate the project-root and module Makefiles.

After editing the configuration, regenerate the project files:

```sh
./embuild regen --regen-all
```

This validates and stores the project configuration, regenerates module and root Makefiles, updates generated files and tool configuration, and refreshes the local wrapper.

## 1. Project metadata

```toml
name = "SE"
config_version = 1
profile = "lab5"
```

| Key | Description |
| --- | --- |
| `name` | Required project name. |
| `config_version` | Embuild-managed configuration format version. The current version is `1`; do not edit it manually. |
| `profile` | Optional name of the active build profile. Omit it to start without an active profile. |

Embuild searches for `embuild.toml` in the current directory and its parent directories. The project root is the directory containing that file.

## 2. Project variables

Project-wide variables are declared in `[variables]`. Values can be a TOML string or an array of strings:

```toml
[variables]
CC = "arm-none-eabi-gcc"
CFLAGS = [ "-mcpu=cortex-m3", "-mthumb", "-O0", "-g" ]
LDFLAGS = "-nostartfiles -Wl,--gc-sections"
APP = "labs/lab5"
```

Use `${NAME}` to reference another Embuild variable. References are expanded recursively. When a referenced variable contains multiple values, those values are joined with spaces at the reference position, preserving the surrounding order. This is useful for composing compiler and linker flags:

```toml
[variables]
COMMON_CFLAGS = [ "-g", "-Wall" ]
CFLAGS = [ "-mcpu=cortex-m3", "${COMMON_CFLAGS}", "-O0" ]
```

Variable names are normalized by Embuild: names are trimmed, converted to uppercase, camel-case boundaries are separated with `_`, and other non-alphanumeric characters are replaced with `_`. Use conventional uppercase names to keep configuration easy to read.

Several list-valued configuration fields accept either a single string or an array of strings. This applies to project and module variables, profile `NAME=value` entries, module compiler flags and dependencies, application linker flags, and Doxygen list settings. When Embuild writes the TOML file, a one-element list is serialized as a string; empty and multi-element lists are serialized as arrays.

Embuild provides built-in variables during configuration expansion. These names do not need to be declared in `[variables]`:

| Built-in name | Available in | Value |
| --- | --- | --- |
| `PROJECT_NAME` | Project and module expansion | The project `name`. |
| `MODULE_<module-name>_PATH` | Project and module expansion | The resolved path of a module, relative to the project root. The module name is derived from the final component of its path. For a module at `drivers`, the name is `drivers` and the variable is `MODULE_DRIVERS_PATH`. |
| `MODULE_NAME` | Module expansion | The module name, derived from the final component of its resolved path. |
| `MODULE_PATH` | Module expansion | The resolved module path. |
| `PROJECT_ROOT` | Module expansion | The relative path from the module directory back to the project root. |
| `BUILD_DIR` | Module expansion | The module build directory, normally `build`. |
| `SRC_DIR` | Module expansion | The module source directory, normally `src`. |
| `INC_DIR` | Module expansion | The module include directory, normally `inc`. |

These Embuild built-ins are available when Embuild expands `${NAME}` in paths, module settings, generated file paths and contents, and tool configuration. The module-scoped `BUILD_DIR`, `SRC_DIR`, and `INC_DIR` values are also emitted as Make variables in each module Makefile. The other built-ins are for Embuild-time expansion and are not automatically passed as variables to GNU Make.

Circular variable references are rejected during project validation. Undefined references are reported when Embuild verifies or expands the affected module or setting. Module variables are added to the module's expansion scope, but conflicting names from project variables, profiles, or named project files are rejected. Names reserved for Embuild or Make internals are also rejected.

<a id="variables-and-make"></a>

### Make variables versus Embuild variables

Use `${NAME}` for Embuild-time expansion in configuration values such as module paths, compiler settings, generated-file paths and contents, and tool configuration paths.

Use Make syntax such as `$(CC)`, `$(BUILD_DIR)`, and `$(TARGET)` in Make recipes and custom target commands. These references are evaluated by Make when the generated Makefile runs. In particular, project-root target commands are passed to Make as written, so use `$(NAME)` rather than assuming `${NAME}` will be expanded there.

A command can override a project variable for one execution with `-D NAME=value`:

```sh
./embuild run build -D APP=labs/lab3
```

The override is temporary and does not rewrite `embuild.toml`.

### Variables included in generated Makefiles

The generated project-root Makefile contains the resolved user-defined project variables from `[variables]`, the persistently active profile, and named project files. Embuild's built-in expansion variables are not automatically emitted as Make variables. A module Makefile contains variables used for its compiler, flags, paths, sources, objects, dependencies, and custom targets. It does not copy every project variable into the module Makefile; `embuild run` supplies project values on the Make command line as described below. Module-specific variables are available to Embuild expansion and to generated commands after `${...}` expansion; they are not all emitted as standalone Make assignments.

| Generated Make variable | Scope | Meaning |
| --- | --- | --- |
| `CC` | Module | The module's resolved C compiler command. |
| `CFLAGS` | Module | The module's resolved compiler flags. |
| `CPPFLAGS` | Module | Generated `-I` include options: the module's `inc` directory and the `inc` directories of its direct library dependencies. |
| `MODULE_NAME` | Module | The module path, as written into the generated Makefile. This Make variable differs from the Embuild expansion built-in of the same name, which is the module's name (the path's final component). |
| `BUILD_DIR`, `SRC_DIR`, `INC_DIR` | Module | The module's build, source, and include directories; conventionally `build`, `src`, and `inc`. |
| `SOURCES`, `OBJECTS`, `DEPS` | Module | Source files found in `src`, their object paths in `build`, and generated dependency-file paths. The generated Makefiles compile `.c` files. |
| `LDFLAGS`, `TARGET` | Application | The application's linker flags and output executable path. `TARGET` is normally `build/<application-name>`; the `OUTPUT` module variable can change the filename. |
| `<dependency>_DIR` | Module | A relative path to each direct or transitive static-library dependency. Application Makefiles also define `<dependency>_BUILD_DIR`, `<dependency>_OBJECTS`, `DEPENDENCY_OBJECTS`, and `DEPENDENCY_OBJECT_GLOBS` for linking. |
| Project variables such as `APP`, `CC`, or `OPENOCD` | Project root | Resolved project/profile/file variables used by root recipes and custom targets. |

Some names are generated or reserved by Embuild and should not be declared as user variables: `MODULE_NAME`, `BUILD_DIR`, `SRC_DIR`, `INC_DIR`, `TARGET`, `SOURCES`, `OBJECTS`, `DEPS`, `MAKE`, and `MAKELEVEL`. GNU Make also provides its own automatic variables, such as `$@` (the current target) and `$<` (the first prerequisite), inside recipes.

### What `embuild run` passes to GNU Make

Embuild invokes the `make` executable with the chosen target and variable assignments. For a project-root target, it passes the project variables referenced by that target and its prerequisite commands, and includes `APP` when the selected project configuration provides it. For a module target, it passes all project variables, the selected profile variables, and explicit `-D` definitions. Values are passed as `NAME=value` arguments, so a value on the command line takes precedence over an assignment in the generated Makefile. For a root target, a one-invocation `--profile` only supplies profile variables referenced by the root target's Makefile dependency/command graph; a persistent active profile is also applied when Makefiles are regenerated. For compiler or linker settings embedded in module Makefiles, select the profile persistently before regeneration.

The effective values are layered in this order:

1. Project variables from `[variables]`.
2. Variables from the active profile, replacing project values with the same normalized name.
3. Variables supplied to `embuild run` with `-D NAME=value`, replacing both earlier values for that invocation.
4. Application selection from `--app`, where used, sets `APP` to that application's path. Do not combine `--app` with `-D APP=...`.

For example, if `[profiles.board-a]` defines `APP=apps/board-a`, selecting that profile and running `embuild run build -p` makes the root `build` target build that application. `-p` with no value tells `run` to keep the profile currently selected in `embuild.toml`; `-p board-a` selects a profile only for that invocation. See the [CLI guide](CLI.md#profiles-and-application-selection) for the full set of `run` options and examples.

The layers look like this in practice:

```toml
[variables]
CC = "arm-none-eabi-gcc"
CFLAGS = [ "-mcpu=cortex-m3", "-mthumb", "-O0" ]

[profiles.board-a]
variables = "APP=apps/board-a"

[applications.board-a]
path = "apps/board-a"
cc = "${CC}"
cflags = "${CFLAGS}"
```

After `./embuild profile --select board-a`, `./embuild run build -p` starts the root Makefile with the selected `APP` value (equivalent to `make APP=apps/board-a build` when no other target variables are needed). The generated root target invokes the application Makefile. Because the profile is active while `run` regenerates Makefiles, the app Makefile resolves `CC` and `CFLAGS` from the project/profile configuration. A one-off `./embuild run --module board-a build -p` passes project variables and active profile variables directly to that module's Make process.

## 3. Build profiles

Profiles are named sets of `NAME=value` overrides. The `variables` field accepts one string or an array of strings:

```toml
[profiles.lab3]
variables = "APP=labs/lab3"

[profiles.lab3-debug]
variables = [ "APP=labs/lab3", "OPENOCD_GDB=" ]
```

The value is split at the first `=`. An empty value is valid, as in `OPENOCD_GDB=`. Profile names may contain letters, numbers, `.`, `_`, and `-`.

Select the default profile in the project file with `profile = "lab3"`, or choose one for a command:

```sh
./embuild profile --select lab3-debug
./embuild run deploy --profile lab3-debug
```

A selected profile overrides project-wide variables with the same normalized name. Explicit `-D` values supplied to `embuild run` take precedence for that execution.

To persist a selected profile and use it for subsequent builds, select it in the CLI, then use `-p` with no value to keep the current selection:

```sh
./embuild profile --select lab3-debug
./embuild run build -p
```

To select a profile for just one build without changing the saved `profile` key:

```sh
./embuild run build --profile lab3
```

Embuild creates two default profiles for each application when they do not already exist:

- `<application>` sets `APP` to that application's module path and `APP_NAME` to the application name.
- `<application>-debug` sets the same `APP` and `APP_NAME` values. It is a profile name only; configure any debug-specific compiler or deployment settings yourself.

Existing profiles with those names are preserved, so you can define your own versions.

## 4. Static libraries and applications

Static libraries are declared under `[dependencies.<module-name>]`. Applications are declared under `[applications.<application-name>]`.

```toml
[dependencies.CMSIS_CORE_LPC17xx]
path = "CMSIS_CORE_LPC17xx"
cc = "${CC}"
cflags = "${CFLAGS}"
dependencies = []

[dependencies.drivers]
path = "drivers"
cc = "${CC}"
cflags = "${CFLAGS}"
dependencies = [ "CMSIS_CORE_LPC17xx", "utils" ]

[applications.lab5]
path = "labs/lab5"
cc = "${CC}"
cflags = "${CFLAGS}"
ldflags = "${LDFLAGS}"
dependencies = "drivers"
```

| Key | Applies to | Description |
| --- | --- | --- |
| `path` | Both | Module directory, relative to the project root. |
| `cc` | Both | C compiler command or an Embuild variable reference. |
| `cflags` | Both | Compiler flags. Use a string or an array; arrays are recommended for separate flags. |
| `dependencies` | Both | Names of static-library modules required by this module. A single name may be written as a string or as a one-element array. |
| `ldflags` | Applications | Linker flags used when linking the application. |
| `variables` | Both | Optional module-specific variables, declared in a nested `[...variables]` table. |
| `targets` | Both | Optional module-level custom Make targets, declared in nested `[...targets.<target-name>]` tables. |
| `files` | Both | Optional module-managed files, declared as nested `[[...files]]` tables. |

The table name is the module name; `path` is its directory. Paths are resolved from the project root and may use project variables.

Only static libraries can be dependencies. Applications cannot depend on other applications. Embuild validates missing dependencies, self-dependencies, and circular library dependencies. Dependencies are resolved transitively: an application that depends on `drivers` also links the objects of the libraries required by `drivers`.

### Module-specific variables

Use a nested `variables` table for settings that belong to only one module:

```toml
[applications.lab5.variables]
BOARD = "lpc1756"
OUTPUT = "firmware"
```

For applications, `OUTPUT` changes the output executable's filename; by default, the executable uses the application name. `POST_BUILD` can define one or more commands to run after linking. These commands can refer to Make variables such as `$(TARGET)` and `$(BUILD_DIR)`:

```toml
[applications.lab5.variables]
POST_BUILD = "$(OBJCOPY) -O binary $(TARGET) $(BUILD_DIR)/firmware.bin"
```

Module variables are layered after project and active-profile variables in that module's expansion scope, so a module variable with the same name takes precedence there. Avoid reusing shared variable names unless that override is intentional. Embuild rejects module variables that conflict with its reserved module built-ins.

### Module build behavior

Embuild generates a Makefile for every module. The generated module Makefiles use `src`, `inc`, and `build` as the conventional source, include, and build directories.

For a static library, `all` invokes `build`, `build` compiles the module's C sources into object files, and `clean` removes its build directory. For an application, `build` compiles the application's C sources and links them with the object files from its transitive library dependencies. The application Makefile also runs configured `POST_BUILD` commands after linking.

The generated compiler include flags contain the module's own include directory and the include directories of its direct dependencies. Do not edit generated module Makefiles manually; change `embuild.toml` and regenerate them.

## 5. Custom Make targets

<a id="custom-make-targets"></a>

### Project-root targets

Declare project-root targets under `[targets.<target-name>]`:

```toml
[targets.deploy]
dependencies = [ "build" ]
commands = [
    "$(OPENOCD) -f $(OPENOCD_INTERFACE) -f $(OPENOCD_TARGET) -c \"program $(FIRMWARE_BIN) verify reset exit\""
]
description = "Program and reset the selected firmware."
usage = "embuild run deploy"
```

### Module targets

Declare module targets under `[dependencies.<module-name>.targets.<target-name>]` or `[applications.<application-name>.targets.<target-name>]`:

```toml
[applications.lab5.targets.flash]
dependencies = [ "build" ]
commands = [ "$(OPENOCD) -f $(OPENOCD_TARGET) -c \"program $(TARGET) verify reset exit\"" ]
description = "Flash the application."
usage = "make flash"
```

| Key | Description |
| --- | --- |
| `dependencies` | Target prerequisites. For project-root targets, entries may name another root target or use `module:target` to depend on a target in a module. |
| `commands` | Shell commands executed by Make, in the order listed. |
| `description` | Optional human-readable description shown by target discovery and embedded in the generated Makefile metadata. |
| `usage` | Optional usage example shown by target discovery and embedded in the generated Makefile metadata. |
| `phony` | Optional flag for module targets. Module custom targets are phony by default; set `false` when a module target represents a real file. Project-root custom targets are emitted as phony targets. |

Project-root dependencies can refer to a module target using `module:target`. Embuild exposes that dependency in the root Makefile through a proxy target named `module--target`. For example, `drivers:clean` is mapped to `drivers--clean`.

The built-in targets are `all`, `build`, and `clean`. `all` depends on `build`. The `all` target cannot be overridden. `build` and `clean` can be customized: Embuild merges the custom dependencies and commands with the generated behavior rather than replacing it. Custom dependencies and commands are placed before the generated defaults.

At the project root, the default `build` target builds the application selected by `APP`; when `APP` is not set, it builds every application. The default `clean` target cleans every module. At module level, the default `build` compiles the library or builds the application, and the default `clean` removes that module's build directory.

When `[doxygen]` is configured, Embuild generates a project-root `docs` target unless a custom `[targets.docs]` target is defined. A custom `docs` target takes precedence over the generated one.

Target names may contain letters, numbers, `.`, `_`, and `-`. Names reserved for non-overridable built-in targets cannot be used for custom targets. Embuild checks target dependency cycles during project validation.

## 6. Managed files

Use `[[files]]` to declare files relative to the project root. A file can either be generated from `content` or referenced without being overwritten:

```toml
[[files]]
path = "firmware/linker.ld"
name = "LINKER_SCRIPT"
```

When `content` is omitted, Embuild verifies that the path refers to an existing regular file inside the project root and leaves its contents unchanged. `name` creates a project variable containing the resolved path, so other settings can refer to it as `${LINKER_SCRIPT}`.

To generate or replace a file, provide `content`:

```toml
[[files]]
path = "config/build_info.h"
content = "#define FIRMWARE_VERSION \"1.0\""
executable = false
```

| Key | Description |
| --- | --- |
| `path` | Required path, normally relative to the project root. Embuild expands variable references. Keep project-managed file paths inside the project root. |
| `name` | Optional project variable name whose value is the resolved file path. It must be a valid variable identifier and must not conflict with another project variable. |
| `content` | Optional file contents. When present, the file is written during regeneration and `${...}` references are expanded first. When absent, the file is only verified. |
| `executable` | Optional boolean, default `false`. When `true`, Embuild marks the file executable after writing or verifying it. |

Modules can also declare managed files. Their paths are relative to the module directory, and module variables are expanded in the path and content:

```toml
[[applications.lab5.files]]
path = "config/board.h"
content = "#define BOARD_NAME \"LPC1756\""
```

Module file paths must remain inside their module directory. A module file without `content` is verified and not overwritten.

## 7. Doxygen

Doxygen integration is optional. Add a `[doxygen]` section to enable the generated `docs` target:

```toml
[doxygen]
executable = "doxygen"
output_dir = "docs/api"
input = "docs/mainpage.dox"
exclude = "CMSIS_CORE_LPC17xx"
exclude_patterns = "*/build/*"
file_patterns = [ "*.c", "*.h", "*.dox" ]
predefined = []
recursive = true
extra_args = []
```

| Key | Default | Description |
| --- | --- | --- |
| `executable` | `"doxygen"` | Doxygen executable name or path. |
| `doxyfile` | unset | Path to an existing Doxyfile inside the project root. When set, Embuild verifies the file and does not generate or replace a Doxyfile. |
| `output_dir` | `"docs/api"` | Doxygen output directory. |
| `input` | `[]` | Additional input path or paths. All module directories are included automatically unless excluded. |
| `exclude` | `[]` | Paths passed to Doxygen's `EXCLUDE`. A matching module or explicit input path is also removed from the generated input list. |
| `exclude_patterns` | `["*/build/*"]` | File patterns passed to Doxygen's `EXCLUDE_PATTERNS`. |
| `file_patterns` | `["*.c", "*.h", "*.dox"]` | File patterns passed to Doxygen's `FILE_PATTERNS`. |
| `predefined` | `[]` | Preprocessor definitions passed to Doxygen's `PREDEFINED`. |
| `recursive` | `true` | Whether Doxygen scans input directories recursively. |
| `extra_args` | `[]` | Additional command-line arguments appended to the Doxygen invocation. |

The list-valued fields accept either a single string or an array of strings. `input` is additive: it does not replace the module directories that Embuild includes automatically. At least one module directory or explicit input path must remain after exclusions.

When `doxyfile` is not set, Embuild writes a root-level `Doxyfile` during regeneration. The generated configuration enables HTML output, disables LaTeX and Graphviz, and enables C-oriented parsing, static symbol extraction, preprocessing, and the source browser.

Run the generated documentation target with:

```sh
./embuild run docs
```

## 8. Compilation database

Add `[compile_commands]` to generate a compilation database for editor tooling:

```toml
[compile_commands]
output = "compile_commands.json"
```

| Key | Default | Description |
| --- | --- | --- |
| `output` | `"compile_commands.json"` | Output path, relative to the project root. Embuild expands project variables in this path and creates its parent directory if required. |

The database is written during Makefile regeneration. Embuild scans each module's source directory recursively for `.c`, `.cc`, `.cpp`, and `.cxx` files. Each entry contains `directory`, `file`, and `command` fields.

For C files, the command uses the module's `cc` setting. For C++ files, it uses the `CXX` module variable when that variable resolves to a single value; otherwise it falls back to the module's `cc`. The generated command includes the module's include directory, the include directories of its direct dependencies, the module's `cflags`, and the compile output path.

The `[compile_commands]` section generates the JSON file; it does not create a Make target named `compile_commands`. Define a custom `[targets.compile_commands]` target separately if you want to invoke a tool such as `bear` through `embuild run`.

## 9. Module Makefile documentation

The `description` and `usage` values on custom targets are written into generated Makefiles as Embuild documentation comments. The `embuild targets` command reads this metadata to show the module's targets and their usage.

The generated metadata uses the `;;@doc` block format, with `;;@description` and `;;@usage` directives. Descriptions and usage text can span multiple lines. Module references written as `@module-name` are recognized and checked against the modules in the project.

## 10. Complete example

```toml
name = "firmware"
config_version = 1
profile = "board-a"

[variables]
CC = "arm-none-eabi-gcc"
CFLAGS = [ "-mcpu=cortex-m3", "-mthumb", "-O0", "-g" ]
LDFLAGS = [ "-nostartfiles", "-Wl,--gc-sections" ]
APP = "apps/board-a"

[profiles.board-a]
variables = "APP=apps/board-a"

[profiles.board-a-debug]
variables = [ "APP=apps/board-a", "OPENOCD_GDB=" ]

[dependencies.cmsis]
path = "vendor/cmsis"
cc = "${CC}"
cflags = "${CFLAGS}"
dependencies = []

[dependencies.drivers]
path = "drivers"
cc = "${CC}"
cflags = "${CFLAGS}"
dependencies = [ "cmsis" ]

[applications.board-a]
path = "apps/board-a"
cc = "${CC}"
cflags = "${CFLAGS}"
ldflags = "${LDFLAGS}"
dependencies = [ "drivers" ]

[applications.board-a.targets.flash]
dependencies = [ "build" ]
commands = [ "$(FLASH_TOOL) $(TARGET)" ]
description = "Flash the selected application."
usage = "make flash"

[targets.deploy]
dependencies = [ "build", "drivers:clean" ]
commands = [ "$(DEPLOY_TOOL) $(APP)" ]
description = "Build and deploy the selected application."
usage = "./embuild run deploy"

[[files]]
path = "firmware/linker.ld"
name = "LINKER_SCRIPT"

[doxygen]
executable = "doxygen"
output_dir = "docs/api"
input = "docs/mainpage.dox"
exclude = "vendor/cmsis"
recursive = true

[compile_commands]
output = "compile_commands.json"
```

---

## Regeneration and generated files

Embuild owns the generated root and module Makefiles, the generated `Doxyfile` (unless you provide an existing one), the compilation database when configured, and the managed files declared with `content`. These files are refreshed when the corresponding regeneration steps run. Do not make persistent changes directly in generated Makefiles or generated configuration files; update `embuild.toml` instead.

```sh
./embuild regen --regen-project     # validate and store project configuration
./embuild regen --regen-makefiles   # regenerate Makefiles and configured generated outputs
./embuild regen --regen-all         # regenerate project configuration, Makefiles, and wrapper
```
