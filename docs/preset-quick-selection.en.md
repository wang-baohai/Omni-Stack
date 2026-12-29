# Project Preset Quick Selection

Presets generate a new project directory with clean boundaries from the Omni-Stack source repository. The commands never delete files in-place in the current repository. The source of truth for modules, dependencies, ports, and resource usage is scaffold/catalog/modules.yaml; see the complete matrix in [Preset Dependency Matrix](preset-dependency-matrix.en.md).

## Selection Recommendations

| Requirement | Preset | Included Business Boundaries |
|---|---|---|
| Login, RBAC, organization, dictionaries, logs, and basic tasks | core | No workflow or business domains |
| BPMN, approvals, to-dos, and process instances | workflow | core + Workflow |
| Sales, customers, and opportunity management | crm | core + CRM, without supply chain |
| Supplier, procurement, and asset closed loop | supply-chain | Workflow + Master + SRM + Procurement + Asset |
| Full CRM + supply chain + asset suite | full | CRM + supply chain + Asset + Master and full infrastructure |
| Full-stack enterprise ERP business-finance integration closed loop | erp-full | full + Master Data + Inventory + Finance + Sales + Manufacturing + Project + HR (21 modules / 23 services) |

If you are still unsure, start with the smallest preset that satisfies your near-term needs. Adding modules later is safer than manually removing modules from a full project.

The screenshot below shows the explicit module declarations of the six official presets under scaffold/presets/ in the source repository for quick boundary comparison during selection:

![Explicit module declarations of the six official presets in scaffold/presets](images/en-US/evidence-omni-cli-presets.png)

## Usage Steps

Run the following commands from the source repository root. Dependency installation, CLI builds, and execution all run inside the local Docker tools container; learning outputs are written into an isolated generated/my-workflow directory under the repository.

~~~bash
docker compose -p omni-stack-tools -f compose.tools.yaml build cli
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm ci
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run build
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset list
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset explain workflow
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset create workflow --output generated/my-workflow --dry-run
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset create workflow --output generated/my-workflow
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node dist/src/cli.js preset validate workflow --output generated/my-workflow
~~~

Before generation, the CLI displays the dependency closure, backend modules, Compose services, ports, databases, permission roots, and memory estimate. The output directory must not exist or must be empty. After generation completes, scaffold.lock records the source version, preset version, module versions, and template version.

## Required Verification After Generation

First create .env in the generated project from its bundled .env.example and populate it with your own random secrets (see Section 4 of the Custom Preset Tutorial for required variables and isolated project/port/volume/image namespaces; without .env, docker compose config will fail with required variable missing), then run the backend build, npm ci, frontend lint/build, and docker compose config --quiet. Repository maintainers should also run:

~~~bash
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run test:preset-structure
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run test:preset-smoke
~~~

test:preset-golden executes the full build matrix across all six presets and is suitable for nightly or pre-release runs. Fresh database initialization, live startup, and browser smoke tests are runtime acceptance checks and cannot be replaced by structural checks.

## Important Boundaries

- core, workflow, and crm do not start RocketMQ or XXL-JOB Admin; related capabilities must be disabled via configuration or added on demand in a custom preset.
- supply-chain automatically includes Workflow, SRM, and Procurement through dependency closure; intermediate dependencies cannot be skipped.
- Custom combinations must reference existing modules in the catalog; see [Custom Preset Tutorial](custom-preset-tutorial.en.md).
- In-place trimming of the current repository is not supported, and managed files in a generated project must not be manually deleted.
