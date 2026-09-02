import axios, { type AxiosError } from 'axios'
import type {
  AllocationResponse,
  ApiErrorBody,
  JobResponse,
  LocationOption,
  Plan,
  RecommendationMode,
  ZoneSelection,
} from './types'

const client = axios.create({
  baseURL: '/api',
  timeout: 30_000,
})

export async function getPlans(filters: { planNo?: string; status?: string; owner?: string }): Promise<Plan[]> {
  const { data } = await client.get<{ items: Plan[] }>('/plans', { params: filters })
  return data.items
}

export async function startPlan(planId: string): Promise<Plan> {
  const { data } = await client.post<Plan>(`/plans/${planId}/start`)
  return data
}

export async function getJob(planId: string): Promise<JobResponse> {
  const { data } = await client.get<JobResponse>(`/inbound-jobs/${planId}`)
  return data
}

export async function bulkCapacity(planId: string, itemIds: string[], capacity: number): Promise<JobResponse> {
  const { data } = await client.patch<JobResponse>(`/inbound-jobs/${planId}/items/bulk-capacity`, { itemIds, capacity })
  return data
}

export async function updateCapacity(planId: string, itemId: string, capacity: number): Promise<JobResponse> {
  const { data } = await client.patch<JobResponse>(`/inbound-jobs/${planId}/items/${itemId}/capacity`, { capacity })
  return data
}

export async function generatePallets(planId: string): Promise<JobResponse> {
  const { data } = await client.post<JobResponse>(`/inbound-jobs/${planId}/pallets/generate`)
  return data
}

export async function getAllocation(planId: string): Promise<AllocationResponse> {
  const { data } = await client.get<AllocationResponse>(`/inbound-jobs/${planId}/allocation`)
  return data
}

export async function recommend(planId: string, mode: RecommendationMode, overwrite = false): Promise<AllocationResponse> {
  const { data } = await client.post<AllocationResponse>(`/inbound-jobs/${planId}/allocation/recommend`, { mode, overwrite })
  return data
}

export async function zoneRecommend(
  planId: string,
  itemIds: string[],
  zones: ZoneSelection[],
  mode: RecommendationMode,
): Promise<AllocationResponse> {
  const { data } = await client.post<AllocationResponse>(`/inbound-jobs/${planId}/allocation/zone-recommend`, {
    itemIds,
    zones,
    mode,
  })
  return data
}

export async function getLocationOptions(planId: string, query = ''): Promise<LocationOption[]> {
  const { data } = await client.get<LocationOption[]>(`/inbound-jobs/${planId}/allocation/location-options`, { params: { q: query } })
  return data
}

export async function clearAllocations(planId: string, palletIds: string[]): Promise<AllocationResponse> {
  const { data } = await client.post<AllocationResponse>(`/inbound-jobs/${planId}/allocation/clear`, { palletIds })
  return data
}

export async function updatePalletLocation(
  planId: string,
  palletId: string,
  locationCode: string,
  confirmMix = false,
): Promise<AllocationResponse> {
  const { data } = await client.put<AllocationResponse>(`/inbound-jobs/${planId}/pallets/${palletId}/location`, {
    locationCode,
    confirmMix,
  })
  return data
}

export async function completeJob(planId: string): Promise<Plan> {
  const { data } = await client.post<Plan>(`/inbound-jobs/${planId}/complete`)
  return data
}

export function apiError(error: unknown): ApiErrorBody & { status?: number } {
  if (axios.isAxiosError(error)) {
    const axiosError = error as AxiosError<ApiErrorBody>
    return { ...(axiosError.response?.data ?? {}), status: axiosError.response?.status }
  }
  return { message: error instanceof Error ? error.message : '请求失败' }
}
