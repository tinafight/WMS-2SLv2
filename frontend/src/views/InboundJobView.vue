<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, ArrowRight, Box, Check, Refresh, Upload } from '@element-plus/icons-vue'
import { apiError } from '../api'
import { useInboundJobStore } from '../stores/inboundJob'
import type { Item } from '../types'

const route = useRoute()
const router = useRouter()
const store = useInboundJobStore()
const selectedItemIds = ref<string[]>([])
const bulkLimit = ref(100)
const actionLoading = ref('')
const capacityDrafts = ref<Record<string, number | undefined>>({})
const capacitySavingItemId = ref('')

const planId = computed(() => String(route.params.planId))
const job = computed(() => store.job)
const totalQuantity = computed(() => job.value?.items.reduce((sum, item) => sum + item.quantity, 0) ?? 0)
const totalPallets = computed(() => job.value?.pallets.length ?? 0)
const skuCount = computed(() => job.value ? new Set(job.value.items.map(item => item.sku)).size : 0)
const selectedItemCount = computed(() => selectedItemIds.value.length)

const workflowSteps = [
  { title: '入库作业', description: '批次确认' },
  { title: '托盘拆分', description: '按实际装托' },
  { title: '库位分配', description: '推荐或人工选库位' },
  { title: '完成作业', description: '形成正式库存' },
]

function formatNumber(value: number) {
  return new Intl.NumberFormat('zh-CN').format(value)
}

function formatTime(value?: string) {
  return value ? value.slice(0, 16).replace('T', ' ') : '-'
}

function formatLineNo(index: number) {
  return `L${String(index + 1).padStart(3, '0')}`
}

function statusClass(status: string) {
  if (status === 'COMPLETED') return 'status-tag--complete'
  if (status === 'IN_PROGRESS') return 'status-tag--progress'
  return 'status-tag--pending'
}

async function load() {
  try {
    await store.fetchJob(planId.value)
    if (job.value?.items.length) bulkLimit.value = job.value.items[0].maxPalletCapacity
  } catch {
    // The store exposes the error state for the page.
  }
}

function onItemSelectionChange(rows: Array<{ id: string }>) {
  selectedItemIds.value = rows.map(row => row.id)
}

function capacityDraft(item: Item) {
  return Object.prototype.hasOwnProperty.call(capacityDrafts.value, item.id)
    ? capacityDrafts.value[item.id]
    : item.maxPalletCapacity
}

function setCapacityDraft(itemId: string, value: number | undefined) {
  capacityDrafts.value[itemId] = value
}

function clearCapacityDraft(itemId: string) {
  const drafts = { ...capacityDrafts.value }
  delete drafts[itemId]
  capacityDrafts.value = drafts
}

async function saveItemCapacity(item: Item) {
  if (capacitySavingItemId.value === item.id) return
  const capacity = capacityDraft(item)
  if (!Number.isInteger(capacity) || capacity < 1) {
    clearCapacityDraft(item.id)
    ElMessage.warning('单托承载上限必须是大于 0 的整数')
    return
  }
  if (capacity === item.maxPalletCapacity) {
    clearCapacityDraft(item.id)
    return
  }

  const previousCapacity = item.maxPalletCapacity
  capacitySavingItemId.value = item.id
  try {
    await store.updateCapacity(planId.value, item.id, capacity)
    clearCapacityDraft(item.id)
    ElMessage.success('已更新该品项的单托承载上限')
  } catch (cause) {
    capacityDrafts.value[item.id] = previousCapacity
    ElMessage.error(apiError(cause).message ?? '更新承载上限失败')
  } finally {
    capacitySavingItemId.value = ''
  }
}

async function syncCapacity() {
  if (selectedItemIds.value.length === 0) {
    ElMessage.warning('请先勾选需要同步的品项')
    return
  }
  if (!Number.isInteger(bulkLimit.value) || bulkLimit.value < 1) {
    ElMessage.warning('单托承载上限必须是大于 0 的整数')
    return
  }
  actionLoading.value = 'sync'
  try {
    await store.bulkCapacity(planId.value, selectedItemIds.value, bulkLimit.value)
    capacityDrafts.value = {}
    ElMessage.success(`已同步 ${selectedItemIds.value.length} 个品项的单托承载上限`)
  } catch (cause) {
    ElMessage.error(apiError(cause).message ?? '同步承载上限失败')
  } finally {
    actionLoading.value = ''
  }
}

async function generate() {
  const confirmed = await ElMessageBox.confirm(
    '系统将按照每个品项当前的单托最大承载量重新拆分托盘。',
    '批量生成托盘',
    { type: 'info', confirmButtonText: '生成托盘', cancelButtonText: '取消' },
  ).catch(() => false)
  if (!confirmed) return
  actionLoading.value = 'generate'
  try {
    await store.generatePallets(planId.value)
    ElMessage.success(`已生成 ${totalPallets.value} 个托盘`)
  } catch (cause) {
    ElMessage.error(apiError(cause).message ?? '生成托盘失败')
  } finally {
    actionLoading.value = ''
  }
}

async function goAllocation() {
  if (totalPallets.value === 0) {
    ElMessage.warning('请先批量生成托盘')
    return
  }
  await router.push(`/allocation/${planId.value}`)
}

async function completeJob() {
  if (totalPallets.value === 0) {
    ElMessage.warning('请先生成托盘并完成库位分配')
    return
  }
  const confirmed = await ElMessageBox.confirm('完成后将把临时库位转为正式库存，是否继续？', '完成作业', {
    type: 'warning', confirmButtonText: '确认完成', cancelButtonText: '返回检查',
  }).catch(() => false)
  if (!confirmed) return
  actionLoading.value = 'complete'
  try {
    await store.complete(planId.value)
    ElMessage.success('入库作业已完成，正式库存已更新')
    await router.push('/plans')
  } catch (cause) {
    ElMessage.error(apiError(cause).message ?? '完成作业失败，请检查托盘库位')
  } finally {
    actionLoading.value = ''
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div>
    <div v-if="store.error" class="error-state">
      <span class="error-state-text">{{ store.error }}</span>
      <el-button type="danger" plain @click="load">重新加载</el-button>
    </div>
    <template v-else>
      <div v-if="store.loading && !job" class="surface surface-body skeleton-stack">
        <div v-for="index in 5" :key="index" class="skeleton-row" />
      </div>

      <template v-else-if="job">
        <template v-if="totalPallets === 0">
          <header class="detail-page-header">
            <div class="detail-heading-group">
              <button class="detail-back-link" type="button" @click="router.push('/plans')">
                <el-icon><ArrowLeft /></el-icon>
                返回计划管理
              </button>
              <div class="detail-page-kicker">Inbound work / {{ job.plan.planNo }}</div>
              <h1 class="detail-page-title">{{ job.plan.planNo }}</h1>
              <p class="detail-page-description">{{ job.plan.cargoOwner }} · {{ job.plan.warehouseName }} · {{ job.plan.productType }} / {{ skuCount }} 个 SKU</p>
            </div>
            <el-button :icon="Refresh" :loading="store.loading" @click="load">刷新</el-button>
          </header>

          <nav class="workflow-steps" aria-label="入库作业流程">
            <div v-for="(step, index) in workflowSteps" :key="step.title" class="workflow-step" :class="{ 'workflow-step--active': index === 0 }">
              <div class="workflow-step-number">{{ index + 1 }}</div>
              <div class="workflow-step-content">
                <div class="workflow-step-title">{{ step.title }}</div>
                <div class="workflow-step-description">{{ step.description }}</div>
              </div>
              <el-icon v-if="index < workflowSteps.length - 1" class="workflow-step-arrow"><ArrowRight /></el-icon>
            </div>
          </nav>

          <section class="detail-surface" aria-labelledby="batch-info-title">
            <div class="detail-section-header">
              <div>
                <h2 id="batch-info-title" class="surface-title">入库批次信息</h2>
                <p class="surface-subtitle">批次是全部托盘联合规划的边界，推荐不会按柜号顺序锁定货位。</p>
              </div>
              <span class="detail-status-tag">{{ job.plan.statusLabel }}</span>
            </div>
            <div class="detail-summary-grid">
              <div class="detail-summary-item"><div class="detail-summary-label">供应商</div><div class="detail-summary-value">{{ job.plan.cargoOwner }}</div></div>
              <div class="detail-summary-item"><div class="detail-summary-label">仓库</div><div class="detail-summary-value">{{ job.plan.warehouseName }}</div></div>
              <div class="detail-summary-item"><div class="detail-summary-label">柜号</div><div class="detail-summary-value">{{ job.plan.cabinetCount }} 个</div></div>
              <div class="detail-summary-item"><div class="detail-summary-label">SKU</div><div class="detail-summary-value">{{ skuCount }} 个</div></div>
              <div class="detail-summary-item"><div class="detail-summary-label">入库数量</div><div class="detail-summary-value">{{ formatNumber(totalQuantity) }} 件</div></div>
              <div class="detail-summary-item"><div class="detail-summary-label">作业批次</div><div class="detail-summary-value mono-text">{{ job.plan.planNo }}</div></div>
            </div>
          </section>

          <section class="detail-surface" aria-labelledby="detail-items-title">
            <div class="detail-section-header detail-section-header--table">
              <div>
                <h2 id="detail-items-title" class="surface-title">商品明细与托盘拆分</h2>
                <p class="surface-subtitle">推荐货位前必须先按现场实际装托生成具体托盘。</p>
              </div>
              <el-button type="primary" :icon="Box" :loading="actionLoading === 'generate'" @click="generate">批量生成托盘</el-button>
            </div>
            <div class="table-wrap detail-table-wrap">
              <el-table :data="job.items" row-key="id">
                <el-table-column label="行号" width="86">
                  <template #default="{ $index }"><span class="mono-text">{{ formatLineNo($index) }}</span></template>
                </el-table-column>
                <el-table-column prop="cabinetNo" label="柜号" width="110" />
                <el-table-column prop="sku" label="SKU" width="120" />
                <el-table-column prop="productName" label="商品名称" min-width="180" show-overflow-tooltip />
                <el-table-column label="入库数量" width="120" align="right">
                  <template #default="{ row }"><span class="quantity-text">{{ formatNumber(row.quantity) }} 件</span></template>
                </el-table-column>
                <el-table-column label="单托最大承载" width="150" align="right">
                  <template #default="{ row }">
                    <div class="detail-capacity-cell">
                      <el-input-number
                        :model-value="capacityDraft(row)"
                        :min="1"
                        :max="999999"
                        :controls="false"
                        :disabled="Boolean(actionLoading) || capacitySavingItemId === row.id"
                        class="capacity-input capacity-input--detail"
                        :aria-label="`${row.productName} 单托最大承载`"
                        @update:model-value="value => setCapacityDraft(row.id, value)"
                        @change="saveItemCapacity(row)"
                        @blur="saveItemCapacity(row)"
                        @keyup.enter="saveItemCapacity(row)"
                      />
                      <span class="detail-capacity-unit">件</span>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="托盘数" width="100" align="right">
                  <template #default><span class="detail-not-generated">—</span></template>
                </el-table-column>
              </el-table>
            </div>
            <div class="detail-empty-note">尚未生成托盘</div>
          </section>
        </template>

        <template v-else>
          <header class="page-header">
            <div>
              <div class="page-kicker">Inbound operation</div>
              <h1 class="page-title">入库作业</h1>
              <p class="page-description">完成商品核对与托盘拆分后，进入高架库库位分配。</p>
            </div>
            <div class="header-actions">
              <el-button :icon="ArrowLeft" @click="router.push('/plans')">返回计划</el-button>
              <el-button type="primary" :icon="ArrowRight" @click="goAllocation">进入库位分配</el-button>
              <el-button v-if="job.plan.status === 'IN_PROGRESS'" type="success" :icon="Check" :loading="actionLoading === 'complete'" @click="completeJob">完成作业</el-button>
            </div>
          </header>

          <section class="job-info-grid" aria-label="入库基础信息">
            <div class="job-info-item"><div class="job-info-label">入库单号</div><div class="job-info-value mono-text">{{ job.plan.planNo }}</div></div>
            <div class="job-info-item"><div class="job-info-label">作业状态</div><div class="job-info-value"><span class="status-tag" :class="statusClass(job.plan.status)">{{ job.plan.statusLabel }}</span></div></div>
            <div class="job-info-item"><div class="job-info-label">货主 / 仓库</div><div class="job-info-value">{{ job.plan.cargoOwner }} · {{ job.plan.warehouseName }}</div></div>
            <div class="job-info-item"><div class="job-info-label">预约时间</div><div class="job-info-value">{{ formatTime(job.plan.reservationTime) }}</div></div>
          </section>

          <section class="metric-grid" aria-label="当前作业概览">
            <div class="surface metric-card"><div class="metric-label">品项数</div><div class="metric-value">{{ job.items.length }}</div><div class="metric-hint">{{ job.plan.productType }}</div></div>
            <div class="surface metric-card"><div class="metric-label">入库总件数</div><div class="metric-value">{{ formatNumber(totalQuantity) }}</div><div class="metric-hint">按商品明细汇总</div></div>
            <div class="surface metric-card metric-card--accent"><div class="metric-label">已生成托盘</div><div class="metric-value">{{ totalPallets }}</div><div class="metric-hint">生成后可进行库位分配</div></div>
            <div class="surface metric-card"><div class="metric-label">柜号数</div><div class="metric-value">{{ job.plan.cabinetCount }}</div><div class="metric-hint">当前入库计划</div></div>
          </section>

          <div class="job-sections">
            <section class="surface" aria-labelledby="goods-title">
              <div class="surface-body">
                <div class="section-heading">
                  <div><h2 id="goods-title" class="surface-title">商品列表</h2><p class="surface-subtitle">单行承载量可直接编辑并自动保存；批量同步仍按勾选品项执行。</p></div>
                </div>
                <div class="bulk-bar">
                  <div class="bulk-field">
                    <label class="field-label" for="bulk-limit">单托承载上限（件）</label>
                    <el-input-number id="bulk-limit" v-model="bulkLimit" :min="1" :max="999999" controls-position="right" class="w-full" />
                  </div>
                  <el-button type="primary" :icon="Upload" :loading="actionLoading === 'sync'" :disabled="Boolean(capacitySavingItemId)" @click="syncCapacity">批量同步</el-button>
                  <span class="bulk-hint">将当前值写入已勾选品项；未勾选品项保持原值。</span>
                </div>
                <div class="table-wrap">
                  <el-table :data="job.items" row-key="id" @selection-change="onItemSelectionChange">
                    <el-table-column type="selection" width="48" />
                    <el-table-column type="index" label="#" width="52" />
                    <el-table-column prop="cabinetNo" label="柜号" min-width="120" />
                    <el-table-column prop="sku" label="SKU" min-width="120" />
                    <el-table-column prop="productName" label="品名" min-width="150" show-overflow-tooltip />
                    <el-table-column label="入库件数" width="110" align="right">
                      <template #default="{ row }"><span class="quantity-text">{{ formatNumber(row.quantity) }}</span></template>
                    </el-table-column>
                    <el-table-column label="单托最大承载" width="150" align="right">
                      <template #default="{ row }">
                        <el-input-number
                          :model-value="capacityDraft(row)"
                          :min="1"
                          :max="999999"
                          :disabled="Boolean(actionLoading) || capacitySavingItemId === row.id"
                          controls-position="right"
                          class="capacity-input"
                          :aria-label="`${row.productName} 单托最大承载`"
                          @update:model-value="value => setCapacityDraft(row.id, value)"
                          @change="saveItemCapacity(row)"
                          @blur="saveItemCapacity(row)"
                          @keyup.enter="saveItemCapacity(row)"
                        />
                      </template>
                    </el-table-column>
                    <el-table-column label="预计托盘数" width="110" align="right">
                      <template #default="{ row }"><span class="quantity-text primary-text">{{ row.estimatedPalletCount }}</span></template>
                    </el-table-column>
                  </el-table>
                </div>
                <div class="table-count" style="margin-top: 12px;">已选择 {{ selectedItemCount }} 个品项</div>
              </div>
            </section>

            <section class="surface" aria-labelledby="pallet-title">
              <div class="surface-body">
                <div class="pallet-toolbar">
                  <div><h2 id="pallet-title" class="surface-title">托盘明细</h2><p class="surface-subtitle">每托承载量来自上方品项配置，库位将在下一步临时分配。</p></div>
                  <div class="pallet-toolbar-left">
                    <span class="table-count">当前 {{ totalPallets }} 托</span>
                    <el-button type="primary" :icon="Box" :loading="actionLoading === 'generate'" @click="generate">批量生成托盘</el-button>
                  </div>
                </div>
                <div class="table-wrap">
                  <el-table :data="job.pallets" row-key="id" max-height="460">
                    <el-table-column type="index" label="#" width="52" />
                    <el-table-column prop="palletNo" label="托盘号" min-width="165">
                      <template #default="{ row }"><span class="primary-text mono-text">{{ row.palletNo }}</span></template>
                    </el-table-column>
                    <el-table-column prop="cabinetNo" label="柜号" min-width="110" />
                    <el-table-column prop="sku" label="SKU" min-width="110" />
                    <el-table-column prop="productName" label="品名" min-width="150" show-overflow-tooltip />
                    <el-table-column label="本托件数" width="100" align="right">
                      <template #default="{ row }"><span class="quantity-text">{{ formatNumber(row.quantity) }}</span></template>
                    </el-table-column>
                    <el-table-column label="当前库位" min-width="160">
                      <template #default="{ row }"><span class="unassigned">{{ row.locationCode ?? '待分配' }}</span></template>
                    </el-table-column>
                  </el-table>
                </div>
              </div>
            </section>
          </div>
        </template>
      </template>
    </template>
  </div>
</template>
