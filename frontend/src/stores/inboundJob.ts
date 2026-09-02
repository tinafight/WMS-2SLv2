import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  bulkCapacity as bulkCapacityRequest,
  clearAllocations as clearAllocationsRequest,
  completeJob,
  generatePallets as generatePalletsRequest,
  getAllocation,
  getJob,
  recommend as recommendRequest,
  updateCapacity as updateCapacityRequest,
  updatePalletLocation,
  zoneRecommend as zoneRecommendRequest,
} from '../api'
import type { AllocationResponse, JobResponse, RecommendationMode, ZoneSelection } from '../types'

export const useInboundJobStore = defineStore('inbound-job', () => {
  const job = ref<JobResponse | null>(null)
  const allocation = ref<AllocationResponse | null>(null)
  const loading = ref(false)
  const error = ref('')

  const plan = computed(() => allocation.value?.plan ?? job.value?.plan ?? null)

  async function fetchJob(planId: string) {
    loading.value = true
    error.value = ''
    try {
      job.value = await getJob(planId)
    } catch (cause) {
      error.value = cause instanceof Error ? cause.message : '读取入库作业失败'
      throw cause
    } finally {
      loading.value = false
    }
  }

  async function fetchAllocation(planId: string) {
    loading.value = true
    error.value = ''
    try {
      allocation.value = await getAllocation(planId)
    } catch (cause) {
      error.value = cause instanceof Error ? cause.message : '读取库位分配失败'
      throw cause
    } finally {
      loading.value = false
    }
  }

  async function bulkCapacity(planId: string, itemIds: string[], capacity: number) {
    job.value = await bulkCapacityRequest(planId, itemIds, capacity)
    allocation.value = null
  }

  async function updateCapacity(planId: string, itemId: string, capacity: number) {
    job.value = await updateCapacityRequest(planId, itemId, capacity)
    allocation.value = null
  }

  async function generatePallets(planId: string) {
    job.value = await generatePalletsRequest(planId)
    allocation.value = null
  }

  async function recommend(planId: string, mode: RecommendationMode, overwrite = false) {
    allocation.value = await recommendRequest(planId, mode, overwrite)
  }

  async function zoneRecommend(planId: string, itemIds: string[], zones: ZoneSelection[], mode: RecommendationMode) {
    allocation.value = await zoneRecommendRequest(planId, itemIds, zones, mode)
  }

  async function clearAllocations(planId: string, palletIds: string[]) {
    allocation.value = await clearAllocationsRequest(planId, palletIds)
  }

  async function updateLocation(planId: string, palletId: string, locationCode: string, confirmMix = false) {
    allocation.value = await updatePalletLocation(planId, palletId, locationCode, confirmMix)
  }

  async function complete(planId: string) {
    const completedPlan = await completeJob(planId)
    if (allocation.value) allocation.value.plan = completedPlan
    if (job.value) job.value.plan = completedPlan
    return completedPlan
  }

  function reset() {
    job.value = null
    allocation.value = null
    error.value = ''
  }

  return {
    job,
    allocation,
    plan,
    loading,
    error,
    fetchJob,
    fetchAllocation,
    bulkCapacity,
    updateCapacity,
    generatePallets,
    recommend,
    zoneRecommend,
    clearAllocations,
    updateLocation,
    complete,
    reset,
  }
})
