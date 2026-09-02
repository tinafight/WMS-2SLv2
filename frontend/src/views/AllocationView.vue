<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, Check, Delete, MagicStick, Refresh, Search, Select, Setting } from '@element-plus/icons-vue'
import { apiError, getLocationOptions } from '../api'
import { useInboundJobStore } from '../stores/inboundJob'
import ZoneRecommendationDialog from '../components/ZoneRecommendationDialog.vue'
import type { LocationOption, Pallet, RecommendationMode } from '../types'

const route = useRoute()
const router = useRouter()
const store = useInboundJobStore()
const planId = computed(() => String(route.params.planId))
const mode = ref<RecommendationMode>('CONCENTRATION')
const searchText = ref('')
const locationOptions = ref<LocationOption[]>([])
const selectedIds = ref(new Set<string>())
const rememberedLocations = ref(new Map<string, string | undefined>())
const activeLocationPalletId = ref<string | null>(null)
const zoneDialogVisible = ref(false)
const actionLoading = ref('')

const allocation = computed(() => store.allocation)
const pallets = computed(() => allocation.value?.pallets ?? [])
const items = computed(() => allocation.value?.items ?? [])
const filteredPallets = computed(() => {
  const query = searchText.value.trim().toLowerCase()
  if (!query) return pallets.value
  return pallets.value.filter(pallet => [pallet.palletNo, pallet.cabinetNo, pallet.productName, pallet.locationCode ?? '']
    .some(value => value.toLowerCase().includes(query)))
})
const assignedCount = computed(() => pallets.value.filter(pallet => Boolean(pallet.locationCode)).length)
const selectedCount = computed(() => selectedIds.value.size)
const hasAssignments = computed(() => assignedCount.value > 0)

function formatNumber(value: number) {
  return new Intl.NumberFormat('zh-CN').format(value)
}

function statusClass(status: string) {
  if (status === 'COMPLETED') return 'status-tag--complete'
  if (status === 'IN_PROGRESS') return 'status-tag--progress'
  return 'status-tag--pending'
}

function currentLocationOption(pallet: Pallet): LocationOption | null {
  if (!pallet.locationCode) return null
  return {
    code: pallet.locationCode,
    aisleCode: pallet.locationCode.slice(0, 3),
    region: 'FRONT',
    regionLabel: '当前库位',
    xCode: pallet.locationCode.slice(0, 3),
    yCode: '',
    zCode: '',
    side: 'OUTER',
  }
}

function beginLocationSelection(pallet: Pallet) {
  rememberLocation(pallet)
  activeLocationPalletId.value = pallet.id
}

function handleLocationDropdownVisible(pallet: Pallet, visible: boolean) {
  if (visible) {
    activeLocationPalletId.value = pallet.id
  } else if (activeLocationPalletId.value === pallet.id) {
    activeLocationPalletId.value = null
  }
}

function optionsFor(pallet: Pallet) {
  const current = currentLocationOption(pallet)

  // Keep closed selects light. The full catalog is mounted only for the select
  // the user is currently opening, instead of once for every pallet row.
  if (activeLocationPalletId.value !== pallet.id) {
    return current ? [current] : []
  }

  const options = [...locationOptions.value]
  if (current && !options.some(option => option.code === current.code)) {
    options.unshift(current)
  }
  return options
}

function rememberLocation(pallet: Pallet) {
  rememberedLocations.value.set(pallet.id, pallet.locationCode)
}

async function load() {
  try {
    await store.fetchAllocation(planId.value)
    if (allocation.value?.recommendation) mode.value = allocation.value.recommendation.mode
    await loadLocationOptions()
  } catch {
    // Error is rendered from the store.
  }
}

async function loadLocationOptions() {
  if (!pallets.value.length) return
  try {
    locationOptions.value = await getLocationOptions(planId.value)
  } catch (cause) {
    ElMessage.error(apiError(cause).message ?? '读取可选库位失败')
  }
}

function handleSelectionChange(rows: Pallet[]) {
  const visibleIds = filteredPallets.value.map(pallet => pallet.id)
  visibleIds.forEach(id => selectedIds.value.delete(id))
  rows.forEach(row => selectedIds.value.add(row.id))
}

function toggleMobileSelection(pallet: Pallet, checked: boolean | string | number) {
  if (Boolean(checked)) selectedIds.value.add(pallet.id)
  else selectedIds.value.delete(pallet.id)
}

async function handleLocationChange(pallet: Pallet, value: string | undefined) {
  if (!value) return
  activeLocationPalletId.value = null
  const previous = rememberedLocations.value.get(pallet.id)
  try {
    await store.updateLocation(planId.value, pallet.id, value)
    rememberedLocations.value.set(pallet.id, value)
    await loadLocationOptions()
    ElMessage.success(`${pallet.palletNo} 已更新库位`)
  } catch (cause) {
    const parsed = apiError(cause)
    if (parsed.code === 'MIXING_CONFIRMATION_REQUIRED') {
      const confirmed = await ElMessageBox.confirm(
        '该库位的配对位已有不同柜号或 SKU 的托盘，此选择会形成混放。是否确认？',
        '确认混放',
        { type: 'warning', confirmButtonText: '确认选择', cancelButtonText: '保留原库位' },
      ).catch(() => false)
      if (confirmed) {
        try {
          await store.updateLocation(planId.value, pallet.id, value, true)
          rememberedLocations.value.set(pallet.id, value)
          await loadLocationOptions()
          ElMessage.success(`${pallet.palletNo} 已更新库位`)
          return
        } catch (retryCause) {
          ElMessage.error(apiError(retryCause).message ?? '更新库位失败')
        }
      }
    } else {
      ElMessage.error(parsed.message ?? '更新库位失败')
    }
    const current = pallets.value.find(item => item.id === pallet.id)
    if (current) current.locationCode = previous
  }
}

async function runRecommendation(overwrite = false) {
  actionLoading.value = 'recommend'
  try {
    await store.recommend(planId.value, mode.value, overwrite)
    await loadLocationOptions()
    ElMessage.success(`${mode.value === 'CONCENTRATION' ? '集中度优先' : '效率优先'}推荐已完成`)
  } catch (cause) {
    const parsed = apiError(cause)
    if (parsed.code === 'ALLOCATION_EXISTS' && !overwrite) {
      const confirmed = await ElMessageBox.confirm(
        '当前已有临时库位，重新推荐会覆盖全部托盘的临时结果。',
        '覆盖当前推荐',
        { type: 'warning', confirmButtonText: '覆盖并重算', cancelButtonText: '取消' },
      ).catch(() => false)
      if (confirmed) {
        await runRecommendation(true)
        return
      }
    } else {
      ElMessage.error(parsed.message ?? '智能推荐失败')
    }
  } finally {
    actionLoading.value = ''
  }
}

async function clearSelected() {
  if (selectedIds.value.size === 0) {
    ElMessage.warning('请先勾选需要清除库位的托盘')
    return
  }
  const confirmed = await ElMessageBox.confirm(`将清除 ${selectedIds.value.size} 个托盘的临时库位，是否继续？`, '清除已选库位', {
    type: 'warning', confirmButtonText: '确认清除', cancelButtonText: '取消',
  }).catch(() => false)
  if (!confirmed) return
  actionLoading.value = 'clear'
  try {
    await store.clearAllocations(planId.value, [...selectedIds.value])
    selectedIds.value.clear()
    await loadLocationOptions()
    ElMessage.success('已释放所选托盘的临时库位')
  } catch (cause) {
    ElMessage.error(apiError(cause).message ?? '清除库位失败')
  } finally {
    actionLoading.value = ''
  }
}

async function complete() {
  if (assignedCount.value !== pallets.value.length) {
    ElMessage.warning('请先为全部托盘分配具体库位')
    return
  }
  const confirmed = await ElMessageBox.confirm('完成后所有临时库位将转为正式库存，且计划状态变为完成作业。', '完成入库作业', {
    type: 'warning', confirmButtonText: '确认完成', cancelButtonText: '继续检查',
  }).catch(() => false)
  if (!confirmed) return
  actionLoading.value = 'complete'
  try {
    await store.complete(planId.value)
    ElMessage.success('入库作业已完成')
    await router.push('/plans')
  } catch (cause) {
    ElMessage.error(apiError(cause).message ?? '完成作业失败，请检查库位状态')
  } finally {
    actionLoading.value = ''
  }
}

function openZoneDialog() {
  if (pallets.value.length === 0) {
    ElMessage.warning('请先生成托盘')
    return
  }
  zoneDialogVisible.value = true
}

async function afterZoneRecommendation() {
  await load()
  selectedIds.value.clear()
  ElMessage.success('人工划区推荐已完成，容量已同步')
}

watch(filteredPallets, async () => {
  await nextTick()
})

onMounted(() => {
  void load()
})
</script>

<template>
  <div>
    <header class="page-header">
      <div>
        <div class="page-kicker">Location allocation</div>
        <h1 class="page-title">库位分配</h1>
        <p class="page-description">基于固定高架库拓扑，为本次入库作业生成可执行的临时库位方案。</p>
      </div>
      <div class="header-actions">
        <el-button :icon="ArrowLeft" @click="router.push(`/inbound/${planId}`)">返回入库作业</el-button>
        <el-button type="success" :icon="Check" :loading="actionLoading === 'complete'" :disabled="pallets.length === 0" @click="complete">完成作业</el-button>
      </div>
    </header>

    <div v-if="store.error" class="error-state">
      <span class="error-state-text">{{ store.error }}</span>
      <el-button type="danger" plain @click="load">重新加载</el-button>
    </div>

    <template v-else>
      <div v-if="store.loading && !allocation" class="surface surface-body skeleton-stack">
        <div v-for="index in 5" :key="index" class="skeleton-row" />
      </div>

      <template v-else-if="allocation">
        <div class="allocation-overview">
          <section class="surface capacity-surface" aria-labelledby="capacity-title">
            <div class="section-heading capacity-header">
              <div><h2 id="capacity-title" class="surface-title">甬道容量</h2><p class="surface-subtitle">可用 / 总库位 · 蓝色标记为本次入库临时占用 · 悬浮查看结构统计</p></div>
            </div>
            <div class="capacity-grid-wrap">
              <div class="capacity-grid">
                <div v-for="aisle in allocation.capacity" :key="aisle.aisleCode" class="aisle-card">
                  <div class="aisle-heading"><span class="aisle-code">{{ aisle.aisleCode }}</span><span class="aisle-time">门距 {{ aisle.operationSeconds }}s</span></div>
                  <div class="region-grid">
                    <el-tooltip v-for="region in aisle.regions" :key="region.region" placement="top" effect="light" :show-after="500">
                      <template #content>
                        <div style="line-height: 1.8; font-size: 12px;">
                          <strong>{{ aisle.aisleCode }} · {{ region.regionLabel }}</strong><br />
                          总货位：{{ region.totalLocations }}<br />
                          库存已使用：{{ region.occupiedLocations }}<br />
                          本次占用：{{ region.temporaryOccupiedLocations }}<br />
                          可用货位：{{ region.availableLocations }}<br />
                          单空货位：{{ region.singleEmptyLocations }}<br />
                          双空货位：{{ region.doubleEmptyGroups }} 组（{{ region.doubleEmptyGroups * 2 }} 位）<br />
                          停用：{{ region.disabledLocations }}
                        </div>
                      </template>
                      <div
                        class="region-card"
                        :class="[
                          `region-card--${region.region.toLowerCase()}`,
                          { 'region-card--warning': region.availableLocations === 0 },
                        ]"
                      >
                        <div class="region-card-main">
                          <div class="region-name">{{ region.regionLabel }}</div>
                          <div class="region-capacity">
                            <span class="region-capacity-label">可用 / 总库位</span>
                            <strong>{{ region.availableLocations }}</strong>
                            <span class="region-capacity-total">/ {{ region.totalLocations }}</span>
                          </div>
                        </div>
                        <div class="region-card-support">
                          <span class="region-temporary">本次占用 {{ region.temporaryOccupiedLocations }}</span>
                          <span class="region-meta">单空 {{ region.singleEmptyLocations }} · 双空 {{ region.doubleEmptyGroups }} 组</span>
                        </div>
                      </div>
                    </el-tooltip>
                  </div>
                </div>
              </div>
            </div>
          </section>

          <div class="allocation-overview-side">
            <section class="allocation-side-panel" aria-labelledby="pallet-info-title">
              <div class="section-heading section-heading--tight">
                <div><h2 id="pallet-info-title" class="surface-title">托盘信息</h2><p class="surface-subtitle">本次入库作业的托盘与推荐上下文</p></div>
              </div>
              <section class="allocation-summary" aria-label="托盘信息摘要">
                <div class="allocation-summary-item"><div class="allocation-summary-label">托盘总数</div><div class="allocation-summary-value">{{ pallets.length }}</div></div>
                <div class="allocation-summary-item"><div class="allocation-summary-label">已分配 / 总数</div><div class="allocation-summary-value allocation-summary-value--blue">{{ assignedCount }} / {{ pallets.length }}</div></div>
                <div class="allocation-summary-item"><div class="allocation-summary-label">柜号数</div><div class="allocation-summary-value">{{ new Set(pallets.map(pallet => pallet.cabinetNo)).size }}</div></div>
                <div class="allocation-summary-item"><div class="allocation-summary-label">SKU 数</div><div class="allocation-summary-value">{{ new Set(pallets.map(pallet => pallet.sku)).size }}</div></div>
                <div class="allocation-summary-item allocation-summary-item--wide"><div class="allocation-summary-label">当前推荐模式</div><div class="allocation-summary-value allocation-summary-value--mode">{{ mode === 'CONCENTRATION' ? '集中度优先' : '效率优先' }}</div></div>
              </section>
            </section>

            <div class="allocation-recommendation-slot">
              <section v-if="allocation.recommendation" class="allocation-notice allocation-notice--result" aria-live="polite">
                <el-icon class="allocation-notice-icon"><Select /></el-icon>
                <div>
                  <div class="allocation-notice-title">{{ allocation.recommendation.modeLabel }}推荐结果</div>
                  <div class="allocation-notice-text" :title="`${allocation.recommendation.reason} 使用甬道：${allocation.recommendation.aisles.join('、') || '无'}。`">{{ allocation.recommendation.reason }} 使用甬道：{{ allocation.recommendation.aisles.join('、') || '无' }}。</div>
                  <div class="allocation-metrics">
                    <div class="allocation-metric"><div class="allocation-metric-label">混放组</div><div class="allocation-metric-value">{{ allocation.recommendation.mixed ? `${allocation.recommendation.mixedGroupCount} 组` : '未混放' }}</div></div>
                    <div class="allocation-metric"><div class="allocation-metric-label">拆分集中单元</div><div class="allocation-metric-value">{{ allocation.recommendation.splitConcentrationUnitCount }} 个</div></div>
                    <div class="allocation-metric"><div class="allocation-metric-label">SKU 额外甬道</div><div class="allocation-metric-value">{{ allocation.recommendation.skuExtraAisleCount }} 条</div></div>
                    <div class="allocation-metric"><div class="allocation-metric-label">跨甬道柜号</div><div class="allocation-metric-value">{{ allocation.recommendation.crossAisleCabinetCount }} 个</div></div>
                    <div class="allocation-metric"><div class="allocation-metric-label">甬道 / Y 时间</div><div class="allocation-metric-value">{{ allocation.recommendation.aisleSeconds }}s / {{ allocation.recommendation.ySeconds }}s</div></div>
                    <div class="allocation-metric"><div class="allocation-metric-label">总作业时间</div><div class="allocation-metric-value">{{ formatNumber(allocation.recommendation.totalOperationSeconds) }} s</div></div>
                    <div class="allocation-metric"><div class="allocation-metric-label">必要半组</div><div class="allocation-metric-value">{{ allocation.recommendation.necessaryHalfGroupCount }} 组</div></div>
                    <div class="allocation-metric"><div class="allocation-metric-label">柜号额外甬道</div><div class="allocation-metric-value">{{ allocation.recommendation.cabinetExtraAisleCount }} 条</div></div>
                  </div>
                </div>
              </section>
              <section v-else class="allocation-notice allocation-notice--empty">
                <el-icon class="allocation-notice-icon"><MagicStick /></el-icon>
                <div><div class="allocation-notice-title">尚未生成推荐结果</div><div class="allocation-notice-text">选择推荐模式后，可使用智能推荐或人工划区为全部/部分未分配托盘生成临时库位。</div></div>
              </section>
            </div>
          </div>
        </div>

        <section class="surface allocation-table-surface" aria-labelledby="allocation-table-title">
              <div class="table-toolbar">
                <div class="table-toolbar-left">
                  <div><h2 id="allocation-table-title" class="surface-title">托盘货位明细</h2><div class="table-count">已选择 {{ selectedCount }} 个托盘</div></div>
                </div>
                <div class="table-toolbar-right">
                  <el-input v-model="searchText" class="search-box" clearable :prefix-icon="Search" placeholder="搜索托盘 / 柜号 / 品名 / 货位" />
                </div>
              </div>
              <div class="surface-body" style="padding-bottom: 12px;">
                <div class="allocation-actions">
                  <div class="mode-switch" role="group" aria-label="推荐模式">
                    <button class="mode-button" :class="{ active: mode === 'CONCENTRATION' }" @click="mode = 'CONCENTRATION'">集中度优先</button>
                    <button class="mode-button" :class="{ active: mode === 'EFFICIENCY' }" @click="mode = 'EFFICIENCY'">效率优先</button>
                  </div>
                  <el-button type="primary" :icon="MagicStick" :loading="actionLoading === 'recommend'" :disabled="pallets.length === 0" @click="runRecommendation()">智能推荐货位</el-button>
                  <el-button :icon="Setting" :disabled="pallets.length === 0" @click="openZoneDialog">人工划区推荐</el-button>
                  <el-button type="danger" plain :icon="Delete" :loading="actionLoading === 'clear'" :disabled="selectedCount === 0" @click="clearSelected">清除已选库位</el-button>
                  <el-button :icon="Refresh" :loading="store.loading" @click="load">刷新</el-button>
                </div>
              </div>

              <div class="desktop-only table-wrap">
                <el-table
                  v-loading="store.loading"
                  :data="filteredPallets"
                  row-key="id"
                  reserve-selection
                  @selection-change="handleSelectionChange"
                >
                  <el-table-column type="selection" width="48" />
                  <el-table-column type="index" label="#" width="52" />
                  <el-table-column label="托盘号" min-width="155"><template #default="{ row }"><span class="primary-text mono-text">{{ row.palletNo }}</span></template></el-table-column>
                  <el-table-column prop="cabinetNo" label="柜号" min-width="105" />
                  <el-table-column prop="sku" label="SKU" min-width="105" />
                  <el-table-column prop="productName" label="品名" min-width="145" show-overflow-tooltip />
                  <el-table-column label="件数" width="86" align="right"><template #default="{ row }"><span class="quantity-text">{{ formatNumber(row.quantity) }}</span></template></el-table-column>
                  <el-table-column label="当前库位" min-width="245">
                    <template #default="{ row }">
                      <el-select v-model="row.locationCode" class="location-select" filterable placeholder="选择系统库位" @focus="beginLocationSelection(row)" @visible-change="handleLocationDropdownVisible(row, $event)" @change="handleLocationChange(row, $event)">
                        <el-option v-for="option in optionsFor(row)" :key="option.code" :label="`${option.code} · ${option.aisleCode} · ${option.regionLabel}`" :value="option.code" />
                      </el-select>
                    </template>
                  </el-table-column>
                </el-table>
                <el-empty v-if="filteredPallets.length === 0" description="没有匹配的托盘" />
              </div>

              <div class="mobile-only mobile-list">
                <el-empty v-if="filteredPallets.length === 0" description="没有匹配的托盘" />
                <article v-for="pallet in filteredPallets" :key="pallet.id" class="mobile-record">
                  <div class="mobile-record-head">
                    <el-checkbox :model-value="selectedIds.has(pallet.id)" aria-label="选择托盘" @change="toggleMobileSelection(pallet, $event)" />
                    <div class="mobile-record-title">{{ pallet.palletNo }}</div>
                    <span v-if="pallet.locationCode" class="status-tag status-tag--progress">已落位</span>
                    <span v-else class="status-tag status-tag--muted">待分配</span>
                  </div>
                  <div class="mobile-record-grid">
                    <div><div class="mobile-record-label">柜号 / SKU</div><div class="mobile-record-value">{{ pallet.cabinetNo }} · {{ pallet.sku }}</div></div>
                    <div><div class="mobile-record-label">品名 / 件数</div><div class="mobile-record-value">{{ pallet.productName }} · {{ formatNumber(pallet.quantity) }}</div></div>
                  </div>
                  <div style="margin-top: 12px;">
                    <label class="field-label">具体库位</label>
                    <el-select v-model="pallet.locationCode" class="location-select" filterable placeholder="选择系统库位" @focus="beginLocationSelection(pallet)" @visible-change="handleLocationDropdownVisible(pallet, $event)" @change="handleLocationChange(pallet, $event)">
                      <el-option v-for="option in optionsFor(pallet)" :key="option.code" :label="`${option.code} · ${option.aisleCode}`" :value="option.code" />
                    </el-select>
                  </div>
                </article>
              </div>
        </section>
      </template>
    </template>

    <ZoneRecommendationDialog
      v-if="allocation"
      v-model="zoneDialogVisible"
      :plan-id="planId"
      :items="items"
      :pallets="pallets"
      :capacity="allocation.capacity"
      :mode="mode"
      @completed="afterZoneRecommendation"
    />
  </div>
</template>
