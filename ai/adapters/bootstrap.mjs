import { createHash } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { dirname, resolve, sep } from 'node:path'
import { fileURLToPath } from 'node:url'

const canonicalRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..')
export const SUPPORTED_TOOLS = ['codex', 'qoder', 'claude', 'cursor', 'copilot']
export const digest = (content) => createHash('sha256').update(content).digest('hex')

const MARKER_RE = /\n<!-- generated-by: omni-ai; content-sha256: ([0-9a-f]{64}); source: ai\/(?:skills|adapters) -->\n/

/** 为 Markdown/SKILL 内容嵌入自校验摘要，防止静默覆盖用户手工改动。 */
export function generatedSkill(content) {
  const normalized = content.replace(/\r\n?/g, '\n')
  const match = /^---\n[\s\S]*?\n---\n/.exec(normalized)
  if (!match) throw new Error('skill frontmatter missing')
  const head = match[0]
  const body = normalized.slice(head.length)
  return `${head}\n<!-- generated-by: omni-ai; content-sha256: ${digest(head + body)}; source: ai/skills -->\n${body}`
}

/** 为无 frontmatter 的派生入口（CLAUDE.md / copilot-instructions.md）嵌入摘要保护。 */
export function generatedPointerDoc(content) {
  const normalized = content.replace(/\r\n?/g, '\n')
  return `\n<!-- generated-by: omni-ai; content-sha256: ${digest(normalized)}; source: ai/adapters -->\n${normalized}`
}

/** 为 Cursor .mdc 规则转换 frontmatter 并嵌入摘要保护。 */
export function generatedCursorRule(name, content) {
  const normalized = content.replace(/\r\n?/g, '\n')
  const match = /^---\n([\s\S]*?)\n---\n/.exec(normalized)
  if (!match) throw new Error(`skill frontmatter missing: ${name}`)
  const descMatch = match[1].match(/^description:\s*(.+)$/m)
  const description = descMatch ? descMatch[1].trim() : `Omni-Stack skill ${name}`
  const body = normalized.slice(match[0].length)
  const cursorHead = `---\ndescription: ${description}\nalwaysApply: false\n---\n`
  return `${cursorHead}\n<!-- generated-by: omni-ai; content-sha256: ${digest(cursorHead + body)}; source: ai/skills -->\n${body}`
}

export function intactGenerated(content) {
  const match = MARKER_RE.exec(content)
  return Boolean(match && digest(content.replace(MARKER_RE, '')) === match[1])
}

function listCanonicalSkills(skillsRoot) {
  return readdirSync(skillsRoot, { withFileTypes: true })
    .filter((entry) => entry.isDirectory())
    .map((entry) => entry.name)
    .sort()
}

function buildPointerDoc(tool, skillNames) {
  const list = skillNames.map((n) => `- \`${n}\`: \`ai/skills/${n}/SKILL.md\``).join('\n')
  return [
    `# Omni-Stack AI Engineering Instructions (${tool})`,
    '',
    'Canonical rules live in root `AGENTS.md` (and directory-level `AGENTS.md`), system truth lives in `docs/`, and shared AI skills live in `ai/skills/`.',
    '',
    '## Key Constraints',
    '- Execute all builds, tests, migrations, and runtime verification in local Docker (`omni-stack` / `omni-stack-tools`). Never launch host app servers.',
    '- Respect Single Version Authority (`omni-backend/pom.xml`, `tools/omni-cli/package.json`, `scaffold/catalog/modules.yaml`, `database/seed/manifest.yaml`, `ai/manifest.yaml`).',
    '- Run `omni verify --changed` before completing changes and report exact pass/fail/skip evidence.',
    '',
    '## Available Project Skills',
    list,
    '',
  ].join('\n')
}

function planFile(destination, root, expectedContent, rawSourceForMigration = null) {
  const normalizedRoot = `${resolve(root)}${sep}`
  if (!resolve(destination).startsWith(normalizedRoot)) throw new Error('unsafe destination')
  if (existsSync(destination)) {
    const existing = readFileSync(destination, 'utf8').replace(/\r\n?/g, '\n')
    if (existing === expectedContent) return null
    if (existing !== rawSourceForMigration && !intactGenerated(existing)) {
      throw new Error(`user-modified skill: ${destination}`)
    }
  }
  return { destination, generated: expectedContent }
}

export function bootstrap({
  tool,
  apply = false,
  root = resolve(canonicalRoot, '..'),
  skillsRoot = resolve(canonicalRoot, 'skills'),
}) {
  const targetTools = tool === 'all' ? SUPPORTED_TOOLS : [tool]
  for (const t of targetTools) {
    if (!SUPPORTED_TOOLS.includes(t)) {
      throw new Error(`tool must be one of ${SUPPORTED_TOOLS.join(', ')}, or all`)
    }
  }

  const skillNames = listCanonicalSkills(skillsRoot)
  for (const name of skillNames) {
    if (!/^[a-z0-9-]+$/.test(name)) throw new Error(`invalid skill name: ${name}`)
  }

  const planned = []
  for (const currentTool of targetTools) {
    if (currentTool === 'codex' || currentTool === 'qoder' || currentTool === 'claude') {
      const folder = currentTool === 'codex'
        ? '.agents/skills'
        : currentTool === 'qoder'
          ? '.qoder/skills'
          : '.claude/skills'
      const destinationRoot = resolve(root, folder)
      for (const name of skillNames) {
        const source = readFileSync(resolve(skillsRoot, name, 'SKILL.md'), 'utf8').replace(/\r\n?/g, '\n')
        const destination = resolve(destinationRoot, name, 'SKILL.md')
        const item = planFile(destination, destinationRoot, generatedSkill(source), source)
        if (item) planned.push(item)
      }
      if (currentTool === 'claude') {
        const claudeMd = resolve(root, 'CLAUDE.md')
        const item = planFile(claudeMd, root, generatedPointerDoc(buildPointerDoc('Claude Code', skillNames)))
        if (item) planned.push(item)
      }
    } else if (currentTool === 'cursor') {
      const destinationRoot = resolve(root, '.cursor/rules')
      for (const name of skillNames) {
        const source = readFileSync(resolve(skillsRoot, name, 'SKILL.md'), 'utf8').replace(/\r\n?/g, '\n')
        const destination = resolve(destinationRoot, `omni-${name}.mdc`)
        const item = planFile(destination, destinationRoot, generatedCursorRule(name, source))
        if (item) planned.push(item)
      }
    } else if (currentTool === 'copilot') {
      const copilotFile = resolve(root, '.github/copilot-instructions.md')
      const item = planFile(copilotFile, root, generatedPointerDoc(buildPointerDoc('GitHub Copilot', skillNames)))
      if (item) planned.push(item)
    }
  }

  // 全部检查完成才写入；任一用户内容冲突都不会造成半套更新。
  if (apply) {
    for (const item of planned) {
      mkdirSync(dirname(item.destination), { recursive: true })
      writeFileSync(item.destination, item.generated)
    }
  }
  console.log(`${tool}: ${planned.length} ${apply ? 'installed/updated' : 'pending'} entries`)
  return planned
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const args = process.argv.slice(2)
  const tool = args.find((value) => value.startsWith('--tool='))?.slice(7)
  const validToolPattern = new RegExp(`^--tool=(${SUPPORTED_TOOLS.join('|')}|all)$`)
  if (!tool || args.some((value) => !['--apply', '--check'].includes(value) && !validToolPattern.test(value))) {
    throw new Error('unknown arguments')
  }
  const planned = bootstrap({ tool, apply: args.includes('--apply') })
  if (args.includes('--check') && planned.length) process.exitCode = 1
}
