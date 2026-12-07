import { computed, ref, toValue, type MaybeRefOrGetter } from 'vue'
import { listProjects, type ProjectView } from '@/api/project'
import { usePermissionStore } from '@/stores/permission'

/** 单据建单时可选的同法人有效项目，项目 ID 以字符串传递。 */
export function useOrderProjects(legalEntityCode: MaybeRefOrGetter<string>) {
  const permissions = usePermissionStore()
  const projects = ref<ProjectView[]>([])
  const canSelectProject = computed(() => permissions.hasPermission('project:read'))
  const projectOptions = computed(() => projects.value
    .filter((project) => project.status === 'ACTIVE' && project.legalEntityCode === toValue(legalEntityCode).trim())
    .map((project) => ({ value: String(project.id), label: `${project.projectCode} · ${project.projectName}` })))

  async function loadOrderProjects() {
    projects.value = []
    if (!canSelectProject.value) return
    try {
      projects.value = (await listProjects()).data.data
    } catch {
      // 无法装载项目时仍可填写普通单据行，请求层反馈错误。
    }
  }

  return { canSelectProject, projectOptions, loadOrderProjects }
}
