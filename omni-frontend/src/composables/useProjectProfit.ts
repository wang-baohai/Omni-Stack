import { computed, shallowRef, toValue, watch, type MaybeRefOrGetter } from 'vue'
import { getProjectProfit, type ProjectProfitView } from '@/api/finance'
import { usePermissionStore } from '@/stores/permission'

/** 共用 C-18 查看状态，项目、期间或权限改变时清除先前结果。 */
export function useProjectProfit(
  projectId: MaybeRefOrGetter<string | number | undefined>,
  period: MaybeRefOrGetter<string>,
) {
  const permissions = usePermissionStore()
  const canRead = computed(() => permissions.hasPermission('finance:project-profit:read'))
  const profit = shallowRef<ProjectProfitView>()
  let requestVersion = 0

  function clearProfit() {
    requestVersion++
    profit.value = undefined
  }

  watch([() => toValue(projectId), () => toValue(period), () => permissions.permissions], clearProfit, { flush: 'sync' })

  async function loadProfit() {
    clearProfit()
    const requestedProject = toValue(projectId)
    const requestedPeriod = toValue(period)
    if (!requestedProject || !requestedPeriod || !canRead.value) return
    const version = requestVersion
    try {
      const response = await getProjectProfit(requestedProject, requestedPeriod)
      const result = response.data.data
      if (version === requestVersion && result
          && String(result.projectId) === String(requestedProject) && result.period === requestedPeriod) {
        profit.value = result
      }
    } catch {
      // 请求层统一反馈错误，报表保持清空。
    }
  }

  return { profit, canRead, loadProfit }
}
