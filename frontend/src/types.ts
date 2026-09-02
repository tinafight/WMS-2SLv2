export type PlanStatus = 'RESERVATION_COMPLETED' | 'IN_PROGRESS' | 'COMPLETED'
export type RecommendationMode = 'CONCENTRATION' | 'EFFICIENCY'
export type Region = 'FRONT' | 'MIDDLE' | 'BACK'

export interface Plan {
  id: string
  planNo: string
  cargoOwner: string
  warehouseName: string
  productType: string
  cabinetCount: number
  itemCount: number
  reservationTime: string
  status: PlanStatus
  statusLabel: string
  startedAt?: string
  completedAt?: string
}

export interface Item {
  id: string
  cabinetNo: string
  sku: string
  productName: string
  quantity: number
  maxPalletCapacity: number
  estimatedPalletCount: number
}

export interface Pallet {
  id: string
  palletNo: string
  itemId: string
  cabinetNo: string
  sku: string
  productName: string
  quantity: number
  locationCode?: string
}

export interface JobResponse {
  plan: Plan
  items: Item[]
  pallets: Pallet[]
}

export interface RegionCapacity {
  region: Region
  regionLabel: string
  totalLocations: number
  occupiedLocations: number
  temporaryOccupiedLocations: number
  availableLocations: number
  singleEmptyLocations: number
  doubleEmptyGroups: number
  disabledLocations: number
}

export interface AisleCapacity {
  aisleCode: string
  operationSeconds: number
  regions: RegionCapacity[]
}

export interface RecommendationSummary {
  mode: RecommendationMode
  modeLabel: string
  palletCount: number
  mixed: boolean
  mixedGroupCount: number
  splitConcentrationUnitCount: number
  skuExtraAisleCount: number
  crossAisleCabinetCount: number
  cabinetExtraAisleCount: number
  aisles: string[]
  aisleSeconds: number
  ySeconds: number
  totalOperationSeconds: number
  zPriority: number
  necessaryHalfGroupCount: number
  reason: string
  generatedAt: string
}

export interface AllocationResponse {
  plan: Plan
  items: Item[]
  pallets: Pallet[]
  capacity: AisleCapacity[]
  recommendation?: RecommendationSummary
}

export interface LocationOption {
  code: string
  aisleCode: string
  region: Region
  regionLabel: string
  xCode: string
  yCode: string
  zCode: string
  side: 'INNER' | 'OUTER'
}

export interface ZoneSelection {
  aisleCode: string
  region: Region
}

export interface ApiErrorBody {
  code?: string
  message?: string
  details?: Record<string, unknown>
}
