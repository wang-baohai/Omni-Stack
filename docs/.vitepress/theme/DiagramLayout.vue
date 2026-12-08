<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, watch } from 'vue'
import { useData, useRoute } from 'vitepress'
import DefaultTheme from 'vitepress/theme'

const route = useRoute()
const { isDark } = useData()
const definitions = new WeakMap<HTMLElement, string>()
let generation = 0
let sequence = 0

/** 在客户端渲染规范 Markdown 中的图表，保留正文的 v-pre 保护并避免 .vp-doc 段落边距侵入裁切节点文字。 */
async function renderDiagrams() {
  const currentGeneration = ++generation
  await nextTick()
  await document.fonts.ready
  if (currentGeneration !== generation) return

  const containers = [...document.querySelectorAll<HTMLElement>(
    '.vp-doc div.language-mermaid, .vp-doc .omni-mermaid',
  )]
  if (!containers.length) return

  const mermaid = (await import('mermaid')).default
  if (currentGeneration !== generation) return
  mermaid.initialize({
    startOnLoad: false,
    securityLevel: 'strict',
    theme: isDark.value ? 'dark' : 'default',
    fontFamily: 'var(--vp-font-family-base)',
    flowchart: {
      htmlLabels: true,
      padding: 16,
      nodeSpacing: 40,
      rankSpacing: 48,
      useMaxWidth: false,
    },
    themeVariables: {
      fontFamily: 'var(--vp-font-family-base)',
      fontSize: '14px',
    },
  })

  for (const container of containers) {
    const definition = definitions.get(container) ?? container.querySelector('code')?.textContent
    if (!definition || !container.isConnected) continue
    // 临时测算宿主与最终 .omni-mermaid 使用完全一致的字号与行高，杜绝移入 .vp-doc 后因样式漂移导致裁切。
    const renderingHost = document.createElement('div')
    renderingHost.className = 'omni-mermaid-measure-host'
    renderingHost.style.position = 'absolute'
    renderingHost.style.visibility = 'hidden'
    renderingHost.style.fontFamily = 'var(--vp-font-family-base)'
    renderingHost.style.fontSize = '14px'
    renderingHost.style.lineHeight = '1.45'
    renderingHost.setAttribute('aria-hidden', 'true')
    document.body.append(renderingHost)
    try {
      const { svg } = await mermaid.render(`omni-mermaid-${++sequence}`, definition, renderingHost)
      if (currentGeneration !== generation || !container.isConnected) return

      const rendered = document.createElement('div')
      rendered.className = 'omni-mermaid mermaid'
      rendered.tabIndex = 0
      rendered.innerHTML = svg
      const graphic = rendered.querySelector('svg')
      if (!graphic) throw new Error('Mermaid returned no SVG')

      // 大图保留可读字号，由图表容器滚动，避免撑宽整个页面。
      const bounds = graphic.viewBox.baseVal
      if (bounds.width > 0 && bounds.height > 0) {
        graphic.setAttribute('width', String(Math.ceil(bounds.width)))
        graphic.setAttribute('height', String(Math.ceil(bounds.height)))
        graphic.style.maxWidth = 'none'
      }
      definitions.set(rendered, definition)
      container.replaceWith(rendered)
    } catch (error) {
      if (currentGeneration !== generation || !container.isConnected) return
      // 失败时保留原始代码，错误交给浏览器验证与维护者排查。
      container.dataset.diagramError = 'true'
      console.error('Mermaid diagram rendering failed', error)
    } finally {
      renderingHost.remove()
    }
  }
}

onMounted(() => { void renderDiagrams() })
watch([() => route.path, isDark], () => { void renderDiagrams() }, { flush: 'post' })
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <DefaultTheme.Layout />
</template>

<style scoped>
:deep(.vp-doc .omni-mermaid) {
  max-width: 100%;
  margin: 20px 0;
  padding: 16px;
  overflow: auto;
  border: 1px solid var(--vp-c-divider);
  border-radius: 10px;
  background: var(--vp-c-bg-soft);
}

:deep(.vp-doc .omni-mermaid svg) {
  display: block;
}

:deep(.vp-doc .omni-mermaid:focus-visible) {
  outline: 2px solid var(--vp-c-brand-1);
  outline-offset: 2px;
}
</style>
