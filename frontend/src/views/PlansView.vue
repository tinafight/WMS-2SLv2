<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowRight, Refresh, Search } from '@element-plus/icons-vue'
import { apiError, getPlans, startPlan } from '../api'
import type { Plan, PlanStatus } from '../types'

const router = useRouter()
const plans = ref<Plan[]>([])
const loading = ref(false)
const error = ref('')
const startingPlanId = ref('')
const filters = reactive<{ planNo: string; status: PlanStatus | ''; owner: string }>({
  planNo: '',
  status: '',
  owner: '',
})

const pendingCount = computed(() => plans.value.filter(plan => plan.status === 'RESERVATION_COMPLETED').length)
const progressCount = computed(() => plans.value.filter(plan => plan.status === 'IN_PROGRESS').length)
const completedCount = computed(() => plans.value.filter(plan => plan.status === 'COMPLETED').length)

function statusClass(status: PlanStatus) {
  if (status === 'RESERVATION_COMPLETED') return 'status-tag--pending'
  if (status === 'IN_PROGRESS') return 'status-tag--progress'
  return 'status-tag--complete'
}

function formatTime(value: string) {
  return value ? value.slice(0, 16).replace('T', ' ') : '-'
}

async function loadPlans() {
  loading.value = true
  error.value = ''
  try {
    plans.value = await getPlans({
      planNo: filters.planNo || undefined,
      status: filters.status || undefined,
      owner: filters.owner || undefined,
    })
  } catch (cause) {
    error.value = apiError(cause).message ?? '暂时无法读取计划列表'
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.planNo = ''
  filters.status = ''
  filters.owner = ''
  void loadPlans()
}

async function handleStart(plan: Plan) {
  if (plan.status === 'COMPLETED') return
  startingPlanId.value = plan.id
  try {
    await startPlan(plan.id)
    ElMessage.success(`已开启 ${plan.planNo} 的入库作业`)
    await router.push(`/inbound/${plan.id}`)
  } catch (cause) {
    ElMessage.error(apiError(cause).message ?? '开启作业失败')
  } finally {
    startingPlanId.value = ''
  }
}

async function continuePlan(plan: Plan) {
  if (plan.status === 'RESERVATION_COMPLETED') {
    await handleStart(plan)
    return
  }
  await router.push(`/inbound/${plan.id}`)
}

async function viewCompleted(plan: Plan) {
  await ElMessageBox.alert('该演示单据已完成作业，重启后会按固定种子恢复。', '完成作业', { type: 'success' })
  await router.push(`/inbound/${plan.id}`)
}

onMounted(() => {
  void loadPlans()
})
</script>

<template>
  <div>
    <header class="page-header">
      <div>
        <div class="page-kicker">Inbound planning</div>
        <h1 class="page-title">计划管理</h1>
        <p class="page-description">管理预约入库计划，开启作业后进入托盘拆分与高架库货位推荐流程。</p>
      </div>
      <div class="header-actions">
        <el-button :icon="Refresh" :loading="loading" @click="loadPlans">刷新数据</el-button>
      </div>
    </header>

    <section class="metric-grid" aria-label="计划概览">
      <div class="surface metric-card">
        <div class="metric-label">全部入库计划</div>
        <div class="metric-value">{{ plans.length }}</div>
        <div class="metric-hint">固定演示数据</div>
      </div>
      <div class="surface metric-card metric-card--accent">
        <div class="metric-label">预约完成</div>
        <div class="metric-value">{{ pendingCount }}</div>
        <div class="metric-hint">等待开启作业</div>
      </div>
      <div class="surface metric-card">
        <div class="metric-label">作业中</div>
        <div class="metric-value">{{ progressCount }}</div>
        <div class="metric-hint">可继续入库流程</div>
      </div>
      <div class="surface metric-card">
        <div class="metric-label">完成作业</div>
        <div class="metric-value">{{ completedCount }}</div>
        <div class="metric-hint">正式库存已更新</div>
      </div>
    </section>

    <section class="surface filter-surface" aria-labelledby="filter-title">
      <div class="section-heading section-heading--tight">
        <div>
          <h2 id="filter-title" class="surface-title">查询条件</h2>
          <p class="surface-subtitle">支持按入库单号、货主和作业状态快速定位计划。</p>
        </div>
      </div>
      <div class="filter-grid">
        <div>
          <label class="field-label" for="plan-no">入库单号</label>
          <el-input id="plan-no" v-model="filters.planNo" clearable placeholder="输入单号，如 PLN-001" @keyup.enter="loadPlans" />
        </div>
        <div>
          <label class="field-label" for="owner">货主</label>
          <el-input id="owner" v-model="filters.owner" clearable placeholder="输入货主名称" @keyup.enter="loadPlans" />
        </div>
        <div>
          <label class="field-label" for="plan-status">作业状态</label>
          <el-select id="plan-status" v-model="filters.status" clearable placeholder="全部状态" class="w-full">
            <el-option label="预约完成" value="RESERVATION_COMPLETED" />
            <el-option label="作业中" value="IN_PROGRESS" />
            <el-option label="完成作业" value="COMPLETED" />
          </el-select>
        </div>
        <div class="filter-actions">
          <el-button :icon="Refresh" @click="resetFilters">重置</el-button>
          <el-button type="primary" :icon="Search" @click="loadPlans">查询计划</el-button>
        </div>
      </div>
    </section>

    <section class="surface table-surface" aria-labelledby="plan-list-title">
      <div class="table-toolbar">
        <div class="table-toolbar-left">
          <div>
            <h2 id="plan-list-title" class="surface-title">入库计划</h2>
            <div class="table-count">共 {{ plans.length }} 张计划单</div>
          </div>
        </div>
        <div class="table-toolbar-right">
          <span class="table-count">数据来源：当前 DEMO 后端</span>
        </div>
      </div>

      <div v-if="error" class="error-state" style="margin: 14px;">
        <span class="error-state-text">{{ error }}</span>
        <el-button type="danger" plain @click="loadPlans">重新加载</el-button>
      </div>

      <div v-else class="desktop-only table-wrap">
        <el-table v-loading="loading" :data="plans" row-key="id" stripe>
          <el-table-column label="入库单号" min-width="126">
            <template #default="{ row }"><span class="primary-text mono-text">{{ row.planNo }}</span></template>
          </el-table-column>
          <el-table-column label="品类" width="78">
            <template #default="{ row }"><el-tag size="small" effect="plain">{{ row.productType }}</el-tag></template>
          </el-table-column>
          <el-table-column prop="cargoOwner" label="货主" min-width="178" show-overflow-tooltip />
          <el-table-column prop="warehouseName" label="仓库" min-width="128" />
          <el-table-column prop="cabinetCount" label="柜号数" width="78" align="center" />
          <el-table-column prop="itemCount" label="品项数" width="78" align="center" />
          <el-table-column label="预约时间" min-width="140">
            <template #default="{ row }"><span class="secondary-text">{{ formatTime(row.reservationTime) }}</span></template>
          </el-table-column>
          <el-table-column label="状态" width="118">
            <template #default="{ row }"><span class="status-tag" :class="statusClass(row.status)">{{ row.statusLabel }}</span></template>
          </el-table-column>
          <el-table-column label="操作" width="152" fixed="right">
            <template #default="{ row }">
              <div class="table-actions">
                <el-button v-if="row.status !== 'COMPLETED'" type="primary" link :loading="startingPlanId === row.id" @click="continuePlan(row)">
                  {{ row.status === 'IN_PROGRESS' ? '继续作业' : '开启作业' }} <el-icon><ArrowRight /></el-icon>
                </el-button>
                <el-button v-else type="primary" link @click="viewCompleted(row)">查看记录</el-button>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <div class="empty-cell"><el-empty description="暂无符合条件的入库计划" /></div>
          </template>
        </el-table>
      </div>

      <div v-if="!error" class="mobile-only mobile-list">
        <div v-if="loading" class="skeleton-stack">
          <div v-for="index in 4" :key="index" class="skeleton-row" />
        </div>
        <el-empty v-else-if="plans.length === 0" description="暂无符合条件的入库计划" />
        <article v-for="plan in plans" v-else :key="plan.id" class="mobile-record">
          <div class="mobile-record-head">
            <div class="mobile-record-title">{{ plan.planNo }}</div>
            <span class="status-tag" :class="statusClass(plan.status)">{{ plan.statusLabel }}</span>
          </div>
          <div class="mobile-record-grid">
            <div><div class="mobile-record-label">货主</div><div class="mobile-record-value">{{ plan.cargoOwner }}</div></div>
            <div><div class="mobile-record-label">品类</div><div class="mobile-record-value">{{ plan.productType }} · {{ plan.itemCount }} 品项</div></div>
            <div><div class="mobile-record-label">仓库</div><div class="mobile-record-value">{{ plan.warehouseName }}</div></div>
            <div><div class="mobile-record-label">预约时间</div><div class="mobile-record-value">{{ formatTime(plan.reservationTime) }}</div></div>
          </div>
          <div class="mobile-record-actions">
            <el-button v-if="plan.status !== 'COMPLETED'" type="primary" :loading="startingPlanId === plan.id" @click="continuePlan(plan)">
              {{ plan.status === 'IN_PROGRESS' ? '继续作业' : '开启作业' }}
            </el-button>
            <el-button v-else type="primary" plain @click="viewCompleted(plan)">查看记录</el-button>
          </div>
        </article>
      </div>
    </section>
  </div>
</template>

