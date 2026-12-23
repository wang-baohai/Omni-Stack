<script setup lang="ts">
/**
 * @module components/workspace/WorkspaceEntryList
 * 工作台概览的条目列表：只渲染调用方从统一导航派生出的真实目标，不自行拼路径，也不合成兜底链接。
 * 带同源 href 的条目交浏览器原生在新标签打开并加 rel=noopener noreferrer，
 * 因此 Ctrl/中键/复制链接可用且不依赖异步 window.open（不会被弹窗拦截）；
 * 只有路由路径的条目留在当前标签路由；两者都解析不出目标时渲染为禁用按钮，绝不产生可点却无跳转的假入口；
 * href 只含路由路径，不带令牌或认证暂存值；
 * 空集合文案由调用方传入，本组件不猜语义，也不自行发起任何请求。
 * 收藏星按钮由调用方按「是否允许收藏」开启并持有收藏集合，本组件只上抛被点的稳定 ID，
 * 既不读写偏好记录也不判断权限：目标解析不出来的条目连收藏按钮一起禁用，收藏因此永远产生不了入口。
 */
import { computed } from 'vue'
import { useRouter } from 'vue-router'

/** 概览条目：目标字段由统一导航与路由表解析得出，null 表示该跳转方式当前不可用。 */
export interface WorkspaceEntry {
  /** 稳定标识，取导航条目 ID，避免同名应用或菜单互相覆盖。 */
  id: string
  /** 已解析标题。 */
  title: string
  /** 已登记的应用图标；缺少时不生成替代图标。 */
  icon?: string | null
  /** 归属说明，例如所属应用名或菜单分组名。 */
  meta: string
  /** 新标签目标：路由表派生出的同源 href。 */
  href: string | null
  /** 当前标签目标：真实叶子路由路径。 */
  routePath: string | null
}

const props = withDefaults(
  defineProps<{
    items: WorkspaceEntry[]
    emptyText: string
    newTabTitle: string
    /** 视觉布局形态：list（紧凑列表）/ recent（多列轻胶囊）/ bento（L3 精致应用瓦片）。 */
    variant?: 'list' | 'recent' | 'bento'
    /** 已收藏的稳定 ID 集合；为 `null` 时整列不渲染收藏控件，收藏状态仍由调用方的共享记录持有。 */
    favoriteIds?: string[] | null
    /** 未收藏时的按钮提示。 */
    favoriteTitle?: string
    /** 已收藏时的按钮提示。 */
    unfavoriteTitle?: string
    /** 可选渲染条数上限；为空时不截断。 */
    maxItems?: number | null
    /** 可选的条目点击回调；不阻塞原生跳转，用于轻量信标上报。 */
    onEntryClick?: ((item: WorkspaceEntry & { permissionCode?: string }) => void) | null
  }>(),
  { variant: 'list', favoriteIds: null, favoriteTitle: '', unfavoriteTitle: '', maxItems: null, onEntryClick: null },
)

const emit = defineEmits<{ (event: 'toggle-favorite', id: string): void }>()

const router = useRouter()

/** 按上限截断后的展示列表；未设置上限时原样渲染。 */
const displayedItems = computed(() =>
  props.maxItems !== null && props.maxItems > 0 ? props.items.slice(0, props.maxItems) : props.items,
)

/** 该条目当前是否已收藏。 */
function isFavorited(item: WorkspaceEntry): boolean {
  return props.favoriteIds !== null && props.favoriteIds.includes(item.id)
}

/** 条目链接属性：可新标签打开时给真实 href 与 rel，其余渲染为按钮。 */
function entryAttrs(item: WorkspaceEntry): Record<string, string> {
  return item.href === null
    ? { type: 'button' }
    : { href: item.href, target: '_blank', rel: 'noopener noreferrer', title: props.newTabTitle }
}

/** 无任何真实目标的条目保持禁用，避免给出可点却什么都不发生的假入口。 */
function entryDisabled(item: WorkspaceEntry): boolean {
  return item.href === null && item.routePath === null
}

/** 当前标签进入真实目标；新标签条目交浏览器原生处理，点击不改当前标签。 */
function openInCurrentTab(item: WorkspaceEntry): void {
  if (item.href !== null || item.routePath === null) return
  void router.push(item.routePath)
}

/** 条目点击统一出口：先发可选信标，再保持既有原生链接或当前标签跳转语义。 */
function handleEntryClick(item: WorkspaceEntry): void {
  if (!entryDisabled(item)) props.onEntryClick?.(item)
  openInCurrentTab(item)
}
</script>

<template>
  <ul v-if="displayedItems.length > 0" class="entry-list" :class="`entry-list--${props.variant}`">
    <li
      v-for="item in displayedItems"
      :key="item.id"
      class="entry-list__item"
      :class="{ 'entry-list__item--disabled': entryDisabled(item) }"
    >
      <div class="entry-list__row">
        <component
          :is="item.href === null ? 'button' : 'a'"
          v-bind="entryAttrs(item)"
          class="entry-list__link"
          :disabled="entryDisabled(item)"
          @click="handleEntryClick(item)"
        >
          <span v-if="props.variant === 'recent'" class="entry-list__dot" aria-hidden="true" />
          <el-icon v-else-if="item.icon" class="entry-list__icon"><component :is="item.icon" /></el-icon>
          <span class="entry-list__title">{{ item.title }}</span>
          <span class="entry-list__meta">{{ item.meta }}</span>
        </component>
        <button
          v-if="props.favoriteIds !== null"
          type="button"
          class="entry-list__favorite"
          :class="{ 'entry-list__favorite--active': isFavorited(item) }"
          :disabled="entryDisabled(item)"
          :aria-pressed="isFavorited(item)"
          :title="isFavorited(item) ? props.unfavoriteTitle : props.favoriteTitle"
          @click="emit('toggle-favorite', item.id)"
        >
          <el-icon><Star /></el-icon>
          <span class="entry-list__favorite-label">{{ isFavorited(item) ? props.unfavoriteTitle : props.favoriteTitle }}</span>
        </button>
      </div>
    </li>
  </ul>
  <p v-else class="entry-list__empty">{{ props.emptyText }}</p>
</template>

<style scoped lang="scss">
/*
 * 列表只负责排版：支持 list / recent / bento 三种云控制台视觉形态，
 * 窄屏靠 min-width:0 与折行避免横向溢出。
 */
.entry-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.entry-list__item {
  min-width: 0;
}

/* 链接与收藏按钮并排成一行：链接吃掉剩余宽度，按钮自身不裁切也不挤掉标题。 */
.entry-list__row {
  position: relative;
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.entry-list__dot {
  flex: none;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--omni-accent-blue);
  opacity: 0.7;
}

.entry-list__favorite {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  padding: 0;
  border: 0;
  border-radius: var(--omni-radius-sm);
  background: transparent;
  color: var(--omni-text-tertiary);
  font-size: 14px;
  cursor: pointer;
  transition: color var(--omni-duration-fast), background-color var(--omni-duration-fast);
}

.entry-list__favorite:hover,
.entry-list__favorite:focus-visible {
  background: var(--omni-bg-subtle);
  color: var(--omni-accent-blue);
}

.entry-list__favorite--active {
  color: var(--omni-warning);
}

/* 保留可访问名，视觉只留图标避免长语言挤占宽度。 */
.entry-list__favorite-label {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  white-space: nowrap;
}

.entry-list__favorite[disabled],
.entry-list__favorite[disabled]:hover {
  color: var(--omni-text-tertiary);
  background: transparent;
  cursor: default;
  opacity: 0.45;
}

.entry-list__link {
  display: flex;
  flex: 1 1 0;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-width: 0;
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: var(--omni-radius-md);
  background: transparent;
  color: var(--omni-text-primary);
  font-size: 13.5px;
  text-align: left;
  text-decoration: none;
  cursor: pointer;
  transition: border-color var(--omni-duration-fast), background-color var(--omni-duration-fast), color var(--omni-duration-fast);
}

.entry-list__link:hover,
.entry-list__link:focus-visible {
  background: var(--omni-bg-subtle);
  color: var(--omni-accent-blue);
}

.entry-list__link[disabled],
.entry-list__link[disabled]:hover {
  color: var(--omni-text-tertiary);
  background: transparent;
  cursor: default;
}

.entry-list__title {
  min-width: 0;
  overflow-wrap: anywhere;
}

.entry-list__meta {
  flex: none;
  color: var(--omni-text-secondary);
  font-size: 12px;
  overflow-wrap: anywhere;
}

.entry-list__empty {
  margin: 0;
  color: var(--omni-text-secondary);
  font-size: 13px;
}

/* ─── list 形态：右栏「我的收藏」L3 紧凑白底行 ─── */
.entry-list--list {
  .entry-list__row {
    padding-right: 4px;
    border: 1px solid var(--omni-border-subtle);
    border-radius: var(--omni-radius-md);
    background: var(--omni-bg-tile);
    transition: border-color var(--omni-duration-fast);

    &:hover {
      border-color: var(--omni-border-glow);
    }
  }

  .entry-list__link {
    padding: 8px 10px;
    font-size: 13px;

    &:hover {
      background: transparent;
    }
  }
}

/* ─── recent 形态：阿里云风格 3~4 列紧凑「最近访问」条 ─── */
.entry-list--recent {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(175px, 1fr));
  gap: 8px 12px;

  .entry-list__row {
    border-radius: var(--omni-radius-md);
  }

  .entry-list__link {
    justify-content: flex-start;
    padding: 6px 10px;
    font-size: 13px;
    border-radius: var(--omni-radius-md);

    &:hover {
      background: var(--omni-accent-soft);
      color: var(--omni-accent-blue);
    }
  }

  .entry-list__title {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .entry-list__meta {
    display: none;
  }

  .entry-list__favorite {
    opacity: 0.45;
  }

  .entry-list__row:hover .entry-list__favorite,
  .entry-list__favorite--active {
    opacity: 1;
  }
}

/* ─── bento 形态：L2 业务域盒内的 L3 纯白精致应用瓦片 ─── */
.entry-list--bento {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(188px, 1fr));
  gap: 10px;

  .entry-list__row {
    display: block;
    border: 1px solid var(--omni-border-subtle);
    border-radius: var(--omni-radius-md);
    background: var(--omni-bg-tile);
    transition: border-color var(--omni-duration-fast) var(--omni-ease-smooth),
                box-shadow var(--omni-duration-fast) var(--omni-ease-smooth),
                transform var(--omni-duration-fast) var(--omni-ease-smooth);

    &:hover {
      border-color: var(--omni-border-glow);
      box-shadow: var(--omni-shadow-sm);
      transform: translateY(-1px);
    }
  }

  .entry-list__link {
    display: grid;
    grid-template-columns: 34px minmax(0, 1fr);
    gap: 2px 10px;
    align-items: center;
    padding: 12px 34px 12px 12px;

    &:hover {
      background: transparent;
      color: var(--omni-text-primary);
    }
  }

  .entry-list__icon {
    grid-row: 1 / 3;
    display: grid;
    place-items: center;
    width: 34px;
    height: 34px;
    border-radius: var(--omni-radius-md);
    background: var(--omni-accent-soft);
    color: var(--omni-accent-blue);
    font-size: 17px;
  }

  .entry-list__title {
    grid-column: 2;
    font-size: 13.5px;
    font-weight: 600;
    color: var(--omni-text-primary);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .entry-list__meta {
    grid-column: 2;
    font-size: 12px;
    color: var(--omni-text-tertiary);
  }

  .entry-list__favorite {
    position: absolute;
    top: 8px;
    right: 6px;
  }
}

/* ─── 禁用态统一收口 ───
 * 目标解析不出的条目不再使用浏览器默认的 not-allowed 禁止光标（红圈斜杠视觉突兀），
 * 改为普通箭头 + 图标降透明度，并抹掉各形态的悬停反馈，
 * 避免「看起来可点却点不动」的误导；可进入条目继续保留手型光标。
 */
.entry-list__item--disabled {
  .entry-list__row:hover {
    border-color: var(--omni-border-subtle);
    box-shadow: none;
    transform: none;
  }

  .entry-list__link,
  .entry-list__link:hover {
    background: transparent;
    color: var(--omni-text-tertiary);
  }

  .entry-list__icon {
    opacity: 0.55;
  }

  .entry-list__dot {
    opacity: 0.3;
  }
}
</style>
