import assert from 'node:assert/strict'
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { afterEach, describe, it } from 'node:test'
import { SUPPORTED_TOOLS, bootstrap, intactGenerated } from './bootstrap.mjs'

const tempDirs = []

afterEach(() => {
  while (tempDirs.length > 0) {
    const dir = tempDirs.pop()
    if (dir) rmSync(dir, { recursive: true, force: true })
  }
})

function createSkillFixture() {
  const root = mkdtempSync(join(tmpdir(), 'omni-ai-bootstrap-'))
  tempDirs.push(root)
  const skillsRoot = join(root, 'ai', 'skills')
  mkdirSync(join(skillsRoot, 'omni-change'), { recursive: true })
  mkdirSync(join(skillsRoot, 'omni-add-permission'), { recursive: true })
  writeFileSync(
    join(skillsRoot, 'omni-change', 'SKILL.md'),
    '---\nname: omni-change\ndescription: Change workflow\n---\n\nBody of omni-change.\n',
    'utf8',
  )
  writeFileSync(
    join(skillsRoot, 'omni-add-permission', 'SKILL.md'),
    '---\nname: omni-add-permission\ndescription: Add RBAC permission\n---\n\nBody of permission.\n',
    'utf8',
  )
  return { root, skillsRoot }
}

describe('WP-H05-S02 multi-tool AI bootstrap adapter', () => {
  it('supports preview, apply, and idempotent check across all 5 tools', () => {
    const { root, skillsRoot } = createSkillFixture()
    const preview = bootstrap({ tool: 'all', apply: false, root, skillsRoot })
    assert.ok(preview.length >= SUPPORTED_TOOLS.length)
    assert.equal(existsSync(join(root, '.agents/skills/omni-change/SKILL.md')), false)

    const applied = bootstrap({ tool: 'all', apply: true, root, skillsRoot })
    assert.equal(applied.length, preview.length)

    // 校验 5 个工具派生入口均存在且携带自校验摘要
    const expectedFiles = [
      '.agents/skills/omni-change/SKILL.md',
      '.qoder/skills/omni-change/SKILL.md',
      '.claude/skills/omni-change/SKILL.md',
      'CLAUDE.md',
      '.cursor/rules/omni-omni-change.mdc',
      '.github/copilot-instructions.md',
    ]
    for (const rel of expectedFiles) {
      const full = join(root, rel)
      assert.equal(existsSync(full), true, `missing ${rel}`)
      assert.equal(intactGenerated(readFileSync(full, 'utf8')), true, `invalid marker in ${rel}`)
    }

    // 幂等二次检查：0 待更新
    const secondCheck = bootstrap({ tool: 'all', apply: false, root, skillsRoot })
    assert.equal(secondCheck.length, 0)
  })

  it('refuses to overwrite user-modified skill or pointer file atomically', () => {
    const { root, skillsRoot } = createSkillFixture()
    bootstrap({ tool: 'claude', apply: true, root, skillsRoot })
    writeFileSync(join(root, 'CLAUDE.md'), '# My custom user claude notes\n', 'utf8')
    assert.throws(
      () => bootstrap({ tool: 'claude', apply: true, root, skillsRoot }),
      /user-modified skill/,
    )
  })
})
