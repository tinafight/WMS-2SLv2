<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ArrowLeft, ArrowRight, Check, Location } from '@element-plus/icons-vue'
import { apiError, zoneRecommend } from '../api'
import type { AisleCapacity, Item, Pallet, RecommendationMode, Region, ZoneSelection } from '../types'

const props = defineProps<{
  modelValue: boolean
  planId: string
  items: Item[]
  pallets: Pallet[]
  capacity: AisleCapacity[]
  mode: RecommendationMode
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  completed: []
}>()

const step = ref(0)
const selectedItemIds = ref<string[]>([])
const selectedZoneKeys = ref<string[]>([])
const loading = ref(false)
const error = ref('')

function physicalAvailable(region: { singleEmptyLocations: number; doubleEmptyGroups: number }) {
  return region.singleEmptyLocations + region.doubleEmptyGroups * 2
}

const zoneOptions: Array<{ key: string; aisleCode: string; region: Region; label: string }> = [
  ...['A01', 'A02', 'A03', 'A04'].flatMap(aisle => [
    { key: `${aisle}-FRONT`, aisleCode: aisle, region: 'FRONT' as Region, label: `${aisle} · 前区` },
    { key: `${aisle}-MIDDLE`, aisleCode: aisle, region: 'MIDDLE' as Region, label: `${aisle} · 中区` },
    { key: `${aisle}-BACK`, aisleCode: aisle, region: 'BACK' as Region, label: `${aisle} · 后区` },
  ]),
]

const pendingCount = computed(() => props.pallets.filter(pallet => selectedItemIds.value.includes(pallet.itemId) && !pallet.locationCode).length)
const selectedCapacity = computed(() => props.capacity.reduce((sum, aisle) => sum + aisle.regions
  .filter(region => selectedZoneKeys.value.includes(`${aisle.aisleCode}-${region.region}`))
  .reduce((regionSum, region) => regionSum + physicalAvailable(region), 0), 0))
const capacityEnough = computed(() => pendingCount.value > 0 && selectedCapacity.value >= pendingCount.value)

function reset() {
  step.value = 0
  selectedItemIds.value = []
  selectedZoneKeys.value = []
  error.value = ''
  loading.value = false
}

function close() {
  emit('update:modelValue', false)
}

function next() {
  if (selectedItemIds.value.length === 0) {
    ElMessage.warning('请至少选择一个品项')
    return
  }
  step.value = 1
}

function back() {
  step.value = 0
}

function toggleZone(key: string, checked: boolean | string | number) {
  const enabled = Boolean(checked)
  const current = new Set(selectedZoneKeys.value)
  if (enabled) current.add(key)
  else current.delete(key)
  selectedZoneKeys.value = [...current]
}

async function submit() {
  if (selectedZoneKeys.value.length === 0) {
    ElMessage.warning('请选择至少一个甬道区域')
    return
  }
  if (!capacityEnough.value) {
    error.value = '所选区域可用货位不足，请扩大划区范围。'
    return
  }
  const zones: ZoneSelection[] = selectedZoneKeys.value.map(key => {
    const option = zoneOptions.find(value => value.key === key)
    return { aisleCode: option?.aisleCode ?? '', region: option?.region ?? 'FRONT' }
  })
  loading.value = true
  error.value = ''
  try {
    await zoneRecommend(props.planId, selectedItemIds.value, zones, props.mode)
    emit('completed')
    close()
  } catch (cause) {
    const parsed = apiError(cause)
    error.value = parsed.message ?? '人工划区推荐失败'
  } finally {
    loading.value = false
  }
}

watch(() => props.modelValue, value => {
  if (value) reset()
})
</script>

<template>
  <el-dialog :model-value="modelValue" title="人工划区推荐" width="720px" destroy-on-close @update:model-value="emit('update:modelValue', $event)">
    <div class="zone-stepper" aria-label="人工划区步骤">
      <div class="zone-step" :class="{ active: step === 0, done: step > 0 }"><span>1</span><b>选择品项</b></div>
      <div class="zone-step-line" :class="{ active: step > 0 }" />
      <div class="zone-step" :class="{ active: step === 1 }"><span>2</span><b>选择区域</b></div>
      <div class="zone-step-line" />
      <div class="zone-step"><span>3</span><b>容量校验</b></div>
    </div>

    <div v-if="step === 0" class="zone-panel">
      <div class="zone-panel-heading">
        <div><h3 class="surface-title">选择待分配品项</h3><p class="surface-subtitle">一次选择某品项的全部未分配托盘，已落位托盘不会重复进入本次划区。</p></div>
        <el-tag effect="plain">已选 {{ selectedItemIds.length }} 项</el-tag>
      </div>
      <el-checkbox-group v-model="selectedItemIds" class="zone-item-list">
        <label v-for="item in items" :key="item.id" class="zone-item-option">
          <el-checkbox :value="item.id">
            <span class="zone-item-main">{{ item.productName }}</span>
            <span class="zone-item-meta">{{ item.cabinetNo }} · {{ item.sku }} · {{ pallets.filter(pallet => pallet.itemId === item.id && !pallet.locationCode).length }} 待分配托</span>
          </el-checkbox>
        </label>
      </el-checkbox-group>
    </div>

    <div v-else class="zone-panel">
      <div class="zone-panel-heading">
        <div><h3 class="surface-title">选择可用区域</h3><p class="surface-subtitle">用户选中的甬道 × 前中后区域是本次推荐的硬边界。</p></div>
        <el-tag type="info" effect="plain">当前模式：{{ mode === 'CONCENTRATION' ? '集中度优先' : '效率优先' }}</el-tag>
      </div>
      <div class="zone-grid">
        <label v-for="zone in zoneOptions" :key="zone.key" class="zone-option" :class="{ selected: selectedZoneKeys.includes(zone.key) }">
          <el-checkbox :model-value="selectedZoneKeys.includes(zone.key)" @change="toggleZone(zone.key, $event)">
            <span class="zone-option-label">{{ zone.label }}</span>
            <span class="zone-option-hint">可选 {{ physicalAvailable(capacity.find(aisle => aisle.aisleCode === zone.aisleCode)?.regions.find(region => region.region === zone.region) ?? { singleEmptyLocations: 0, doubleEmptyGroups: 0 }) }} 位</span>
          </el-checkbox>
        </label>
      </div>
      <div class="zone-capacity-preview" :class="{ insufficient: pendingCount > 0 && !capacityEnough }">
        <el-icon><Location /></el-icon>
        <span>待分配 {{ pendingCount }} 托 · 选区可用 {{ selectedCapacity }} 位</span>
        <strong v-if="pendingCount > 0 && capacityEnough">容量足够</strong>
        <strong v-else-if="pendingCount > 0">请扩大划区范围</strong>
      </div>
    </div>

    <div v-if="error" class="zone-error" role="alert">{{ error }}</div>

    <template #footer>
      <el-button @click="close">取消</el-button>
      <el-button v-if="step === 1" :icon="ArrowLeft" @click="back">上一步</el-button>
      <el-button v-if="step === 0" type="primary" :icon="ArrowRight" @click="next">下一步</el-button>
      <el-button v-else type="primary" :icon="Check" :loading="loading" @click="submit">在选区内推荐</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.zone-stepper { display: flex; align-items: center; margin-bottom: 24px; }
.zone-step { display: flex; align-items: center; gap: 8px; color: #96a4b3; font-size: 12px; white-space: nowrap; }
.zone-step span { display: grid; width: 24px; height: 24px; place-items: center; border: 1px solid #d8e1ea; border-radius: 50%; background: #fff; font-size: 11px; }
.zone-step.active { color: #1d73e8; }
.zone-step.active span, .zone-step.done span { border-color: #1d73e8; color: #fff; background: #1d73e8; }
.zone-step-line { height: 1px; flex: 1; margin: 0 10px; background: #e4eaf1; }
.zone-step-line.active { background: #1d73e8; }
.zone-panel-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; margin-bottom: 15px; }
.zone-item-list { display: flex; flex-direction: column; gap: 8px; }
.zone-item-option, .zone-option { display: block; padding: 10px 12px; border: 1px solid #e3eaf2; border-radius: 5px; background: #fbfcfe; cursor: pointer; }
.zone-item-option:hover, .zone-option:hover, .zone-option.selected { border-color: #b8d4f5; background: #f3f8ff; }
.zone-item-main, .zone-option-label { color: #254665; font-size: 12px; font-weight: 650; }
.zone-item-meta, .zone-option-hint { display: block; margin: 4px 0 0 23px; color: #8090a2; font-size: 11px; }
.zone-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; }
.zone-capacity-preview { display: flex; align-items: center; gap: 8px; margin-top: 16px; padding: 11px 12px; border: 1px solid #d9e8f8; border-radius: 5px; color: #4a6888; background: #f5faff; font-size: 12px; }
.zone-capacity-preview .el-icon { color: #1d73e8; }
.zone-capacity-preview strong { margin-left: auto; color: #16845b; font-size: 11px; }
.zone-capacity-preview.insufficient { border-color: #f0cdd2; color: #a33a48; background: #fff7f8; }
.zone-capacity-preview.insufficient strong { color: #c53b4b; }
.zone-error { margin-top: 14px; padding: 9px 11px; border-radius: 4px; color: #b23545; background: #fff0f2; font-size: 12px; }
@media (max-width: 640px) {
  .zone-step b { display: none; }
  .zone-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .zone-panel-heading { flex-direction: column; }
}
</style>
