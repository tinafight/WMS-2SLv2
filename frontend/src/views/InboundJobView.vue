<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, ArrowRight, Check, Refresh, Upload } from '@element-plus/icons-vue'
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
const estimatedTotalPallets = computed(() => job.value?.items.reduce((sum, item) => sum + item.estimatedPalletCount, 0) ?? 0)
const totalPallets = computed(() => job.value?.pallets.length ?? 0)
const skuCount = computed(() => job.value ? new Set(job.value.items.map(item => item.sku)).size : 0)
const selectedItemCount = computed(() => selectedItemIds.value.length)

const workflowSteps = [
  { title: '入库作业', description: '批次确认' },
  { title: '托盘数量', description: '确认预计分托' },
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
    ElMessage.warning('请先勾选需要调整的品项')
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
    ElMessage.success(`已调整 ${selectedItemIds.value.length} 个品项的单托承载上限，预计托盘数已更新`)
  } catch (cause) {
    ElMessage.error(apiError(cause).message ?? '批量调整承载上限失败')
  } finally {
    actionLoading.value = ''
  }
}

async function goAllocation() {
  if (actionLoading.value) return
  if (totalPallets.value > 0) {
    await router.push(`/allocation/${planId.value}`)
    return
  }

  const confirmed = await ElMessageBox.confirm(
    '系统将按照各品项当前的单托最大承载量生成托盘，生成成功后进入库位分配。',
    '确认托盘数量并进入库位分配',
    { type: 'info', confirmButtonText: '生成并进入分配', cancelButtonText: '返回调整' },
  ).catch(() => false)
  if (!confirmed) return

  actionLoading.value = 'allocation'
  try {
    await store.generatePallets(planId.value)
    ElMessage.success(`已生成 ${totalPallets.value} 个托盘，正在进入库位分配`)
    await router.push(`/allocation/${planId.value}`)
  } catch (cause) {
    ElMessage.error(apiError(cause).message ?? '生成托盘失败，请检查单托承载配置')
  } finally {
    actionLoading.value = ''
  }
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
                <h2 id="detail-items-title" class="surface-title">商品明细与托盘数量</h2>
                <p class="surface-subtitle">调整单托承载量并确认预计托盘数；点击页面底部下一步后才生成具体托盘。</p>
              </div>
            </div>
            <div class="bulk-bar detail-bulk-bar">
              <div class="bulk-field">
                <label class="field-label" for="bulk-limit">单托承载上限（件）</label>
                <el-input-number id="bulk-limit" v-model="bulkLimit" :min="1" :max="999999" controls-position="right" class="w-full" />
              </div>
              <el-button type="primary" :icon="Upload" :loading="actionLoading === 'sync'" :disabled="Boolean(capacitySavingItemId)" @click="syncCapacity">批量调整上限</el-button>
              <span class="bulk-hint">将当前值写入已勾选品项并重新计算预计托盘数，不会生成托盘。</span>
            </div>
            <div class="table-wrap detail-table-wrap">
              <el-table :data="job.items" row-key="id" @selection-change="onItemSelectionChange">
                <el-table-column type="selection" width="48" />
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
                <el-table-column label="预计托盘数" width="110" align="right">
                  <template #default="{ row }"><span class="quantity-text primary-text">{{ row.estimatedPalletCount }}</span></template>
                </el-table-column>
              </el-table>
            </div>
            <div class="detail-empty-note">数量确认后，点击“下一步”生成托盘并进入库位分配。</div>
          </section>
          <div class="detail-page-footer-actions">
            <div class="detail-page-footer-summary">
              <span class="detail-page-footer-label">预计下一步分出</span>
              <strong>{{ estimatedTotalPallets }}</strong>
              <span class="detail-page-footer-unit">托</span>
              <span class="detail-page-footer-hint">当前仅为计算结果，具体托盘号和库位将在下一页展示</span>
            </div>
            <el-button type="primary" :icon="ArrowRight" :loading="actionLoading === 'allocation'" @click="goAllocation">下一步：生成托盘并进入库位分配</el-button>
          </div>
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
                  <div><h2 id="goods-title" class="surface-title">商品列表</h2><p class="surface-subtitle">单行承载量可直接编辑并自动保存；批量调整按勾选品项执行。</p></div>
                </div>
                <div class="bulk-bar">
                  <div class="bulk-field">
                    <label class="field-label" for="bulk-limit">单托承载上限（件）</label>
                    <el-input-number id="bulk-limit" v-model="bulkLimit" :min="1" :max="999999" controls-position="right" class="w-full" />
                  </div>
                  <el-button type="primary" :icon="Upload" :loading="actionLoading === 'sync'" :disabled="Boolean(capacitySavingItemId)" @click="syncCapacity">批量调整上限</el-button>
                  <span class="bulk-hint">将当前值写入已勾选品项并重新计算预计托盘数；未勾选品项保持原值。</span>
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

            <section class="surface pallet-summary-surface" aria-labelledby="pallet-title">
              <div class="surface-body">
                <div class="pallet-toolbar">
                  <div>
                    <h2 id="pallet-title" class="surface-title">托盘数量已确认</h2>
                    <p class="surface-subtitle">托盘号、每托件数和库位信息请在库位分配页面查看。</p>
                  </div>
                  <span class="pallet-count-label">已生成 <strong>{{ totalPallets }}</strong> 托</span>
                </div>
                <div class="pallet-summary-panel">
                  <div class="pallet-summary-count-block">
                    <span class="pallet-summary-label">本次分出托盘数</span>
                    <strong class="pallet-summary-count">{{ totalPallets }}<small>托</small></strong>
                  </div>
                  <div class="pallet-summary-details">
                    <div class="pallet-summary-detail">
                      <span>品项数</span>
                      <strong>{{ job.items.length }} 个</strong>
                    </div>
                    <div class="pallet-summary-detail">
                      <span>入库总件数</span>
                      <strong>{{ formatNumber(totalQuantity) }} 件</strong>
                    </div>
                    <div class="pallet-summary-detail">
                      <span>拆分规则</span>
                      <strong>按品项单托承载上限</strong>
                    </div>
                  </div>
                  <div class="pallet-summary-next-step">
                    <el-icon><Check /></el-icon>
                    <span>数量已确认。进入“库位分配”后查看具体托盘号、每托件数并完成库位分配。</span>
                  </div>
                </div>
              </div>
            </section>
          </div>
          <div class="detail-page-footer-actions detail-page-footer-actions--generated">
            <div class="detail-page-footer-summary">
              <span class="detail-page-footer-label">当前已生成</span>
              <strong>{{ totalPallets }}</strong>
              <span class="detail-page-footer-unit">托</span>
              <span class="detail-page-footer-hint">进入下一页后查看托盘号、每托件数并完成库位分配</span>
            </div>
            <el-button type="primary" :icon="ArrowRight" :loading="actionLoading === 'allocation'" @click="goAllocation">进入库位分配</el-button>
          </div>
        </template>
      </template>
    </template>
  </div>
</template>
