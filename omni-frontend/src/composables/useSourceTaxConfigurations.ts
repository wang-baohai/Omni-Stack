import { ref } from 'vue'
import { listSourceTaxConfigurations, type TaxConfiguration, type TaxDirection } from '@/api/tax'

/** 单据来源可选的配置版本，忽略旧币种的晚到查询结果。 */
export function useSourceTaxConfigurations(direction: TaxDirection) {
  const taxConfigurations = ref<TaxConfiguration[]>([])
  let requestVersion = 0

  async function loadTaxConfigurations(value: string) {
    const version = ++requestVersion
    const currency = value.trim()
    taxConfigurations.value = []
    if (!/^[A-Z]{3}$/.test(currency)) return
    const result = (await listSourceTaxConfigurations(direction, currency)).data.data
    if (requestVersion === version) taxConfigurations.value = result
  }

  return { taxConfigurations, loadTaxConfigurations }
}
