# What a preset is: source subset vs generated project

A "preset" is not a second codebase; it is a named module selection. `scaffold/presets/*.yaml` lists only explicit modules, while the real component set is computed from dependencies in scaffold/catalog/modules.yaml. Understanding this is the basis for judging the benefit and cost of trimming.

## Explicit modules and the dependency closure

Take core:

```yaml
id: core
displayName: Core platform
description: Authentication, RBAC, organization, dictionary, logs and base jobs.
modules: [base, gateway, mysql, redis, nacos]
```

The file has 5 explicit modules, but base depends on auth, auth and nacos depend on platform, and gateway depends on base. The current CLI resolution yields 7 modules:

```text
platform, auth, base, nacos, gateway, mysql, redis
```

So always separate two things:

- Explicit modules: the selection written by a person.
- Dependency closure: the actual module set computed by the catalog.

Changing only the explicit list without checking the closure easily leads to "not selected means absent." For example, auth is not written directly, yet core's closure contains it because login and permissions are prerequisites of the base platform.

## Two ways to use a preset

| Way | Command shape | Output | Use case |
|---|---|---|---|
| Source subset | dev up --preset core | Starts the services for the closure inside the current source tree | Reading source, debugging, developing in the same repository |
| Generated project | preset create core --output ... | A new trimmed project with its own lock, docs and AI entry points | Delivering an independent project, starting from a smaller codebase |

They are not synonyms:

- A source subset keeps the full source tree and only starts fewer services; unselected modules may still be on disk.
- A generated project trims modules, frontend assets, docs, seeds and config references; the output must be self-contained and must not depend on the original repository path.
- Both still need database migration, seeds, private configuration and Nacos authentication; trimming reduces components, not these prerequisites.

The screenshot below shows the runtime status when all containers in the standard omni-stack Docker Compose project are healthy:

![Healthy runtime status of 25 service containers in the Docker Compose cluster](../images/en-US/evidence-docker-compose-ps.png)

## Benefits and costs

Benefits

- Fewer services, ports and processes; a smaller startup and troubleshooting surface.
- Permissions, menus, gateway routes and migrations revolve around the selected closure, with less noise when reading.
- A generated project can be delivered independently without carrying unneeded business.

Costs

- A preset describes module selection only; it does not fill secrets, tenants, port-conflict handling or external dependencies.
- A trimmed project still runs migrations and seeds; without a database, authentication and permissions cannot work.
- Resources are not zero. The catalog gives minimum/recommended memory hints per module; core's seven modules sum to 3328 MB minimum and 5632 MB recommended. This is the arithmetic sum of configuration hints, not measured usage; actual values depend on JVM, database cache, build and host load.
- Fewer components does not mean zero complexity: Nacos configuration, gateway assertions, database connections and logs still need to be understood.

## Positioning of the six presets

| Preset | One line | Detail page |
|---|---|---|
| core | Authentication, RBAC, organization, dictionary, logs and base platform | [core preset](preset-core.en.md) |
| workflow | Adds a standalone approval service to the base | [workflow preset](preset-workflow.en.md) |
| crm | Adds the CRM sales pipeline | [crm preset](preset-crm.en.md) |
| supply-chain | Adds master data, SRM, procurement and asset | [supply-chain preset](preset-supply-chain.en.md) |
| full | Union of core platform, workflow, CRM, supply chain and master data | [full preset](preset-full.en.md) |
| erp-full | Complete full-stack combination of all 7 ERP business domains (master data, inventory, finance, sales, manufacturing, project, HR) | [erp-full preset](preset-erp-full.en.md) |

This table gives positioning only and does not copy the dependency matrix; for side-by-side comparison see the [preset selection guide](../preset-quick-selection.en.md) and the [dependency matrix](../preset-dependency-matrix.en.md). Before choosing, look at explicit modules, closure, services, ports and resource hints, not just the preset name.

The screenshot below corresponds to the six official preset YAML declarations and module lists under scaffold/presets/ in the source repository:

![Overview of scaffold/presets YAML configurations for the six official presets](../images/en-US/evidence-omni-cli-presets.png)

## Historical verification snapshot and scope boundaries

The pre-erp-full source-path and generated-path measurement records for the original five presets (core / workflow / crm / supply-chain / full) are archived in the repository evidence file docs/evidence/historical-five-presets-snapshot.md. Historical snapshots preserve only the container counts and stage-level context from that time and cannot replace empty-database first-install checks, current full-coverage gates, or cross-module business closed-loop verification for the current version.

## Four questions before choosing

1. Which identities and permissions are needed? Does core already cover login, tenants, roles, organization and dictionary when there is no business module?
2. Which runtime dependencies are needed? Are database, Redis and Nacos in the closure; are the scheduler and message queue selected?
3. Where does configuration come from? Who provides .env, Nacos configuration and database initialization?
4. Source subset or generated project? The former suits development, the latter delivery; their verification criteria differ.

## An easy-to-miss boundary

core's description includes "base jobs," but the current core closure does not include xxl-job. platform carries common job modules and base contains job-related code and APIs, but the scheduler service is not in core's Compose service set. To actually run system/personal scheduled jobs, choose a preset that includes xxl-job, or explicitly accept "job code exists, scheduler absent." Do not present the presence of module code as a working scheduler.

Next, read [the actual components of the core preset](preset-core.en.md), [the combined capabilities of the full preset](preset-full.en.md), or the [erp-full preset](preset-erp-full.en.md), or return to the [preset selection guide](../preset-quick-selection.en.md).
