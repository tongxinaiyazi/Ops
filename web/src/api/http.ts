import { getAccessToken } from './token-vault'

export interface ApiProblem {
  type?: string
  title: string
  status: number
  detail?: string
  code?: string
  traceId?: string
  fieldErrors?: Record<string, string>
}

export class ApiError extends Error {
  readonly problem: ApiProblem

  constructor(problem: ApiProblem) {
    super(problem.detail ?? problem.title)
    this.name = 'ApiError'
    this.problem = problem
  }
}

interface RequestOptions extends Omit<RequestInit, 'body' | 'headers'> {
  body?: unknown
  headers?: HeadersInit
  skipAuth?: boolean
  skipRefresh?: boolean
}

type RefreshHandler = () => Promise<boolean>

const API_PREFIX = '/api/v1'
const configuredBaseUrl = import.meta.env.VITE_API_BASE_URL?.replace(/\/$/, '') ?? ''
let refreshHandler: RefreshHandler | null = null
let refreshPromise: Promise<boolean> | null = null

export function setRefreshHandler(handler: RefreshHandler): void {
  refreshHandler = handler
}

export function buildApiUrl(path: string): string {
  const normalizedPath = path.startsWith('/') ? path : `/${path}`
  return `${configuredBaseUrl}${API_PREFIX}${normalizedPath}`
}

async function parseProblem(response: Response): Promise<ApiProblem> {
  try {
    const candidate: unknown = await response.json()
    if (isApiProblem(candidate)) {
      return candidate
    }
  } catch {
    // Normalize non-JSON upstream failures without exposing their response body.
  }

  return {
    title: response.statusText || '请求失败',
    status: response.status,
    detail: '服务暂时无法处理该请求，请稍后重试。',
  }
}

function isApiProblem(value: unknown): value is ApiProblem {
  if (typeof value !== 'object' || value === null) {
    return false
  }
  const record = value as Record<string, unknown>
  return typeof record.title === 'string' && typeof record.status === 'number'
}

async function tryRefreshSession(): Promise<boolean> {
  if (!refreshHandler) {
    return false
  }
  refreshPromise ??= refreshHandler().finally(() => {
    refreshPromise = null
  })
  return refreshPromise
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const {
    body,
    headers: configuredHeaders,
    skipAuth = false,
    skipRefresh = false,
    ...fetchOptions
  } = options
  const headers = new Headers(configuredHeaders)
  const token = getAccessToken()
  if (token && !skipAuth) {
    headers.set('Authorization', `Bearer ${token}`)
  }
  if (body !== undefined) {
    headers.set('Content-Type', 'application/json')
  }
  headers.set('Accept', 'application/json, application/problem+json')

  const requestInit: RequestInit = {
    ...fetchOptions,
    headers,
    credentials: 'include',
  }
  if (body !== undefined) {
    requestInit.body = JSON.stringify(body)
  }
  const response = await fetch(buildApiUrl(path), requestInit)

  if (response.status === 401 && !skipRefresh && (await tryRefreshSession())) {
    return request<T>(path, { ...options, skipRefresh: true })
  }

  if (!response.ok) {
    throw new ApiError(await parseProblem(response))
  }

  if (response.status === 204) {
    return undefined as T
  }

  return (await response.json()) as T
}

export function getErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    return error.problem.detail ?? error.problem.title
  }
  if (error instanceof TypeError) {
    return '无法连接服务，请检查网络或稍后重试。'
  }
  return '发生未知错误，请稍后重试。'
}
