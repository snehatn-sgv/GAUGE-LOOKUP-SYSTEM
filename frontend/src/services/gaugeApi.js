import axios from 'axios'

const API_TIMEOUT_MS = 60_000

export const apiBaseUrl = import.meta.env.VITE_API_BASE_URL?.trim() || window.location.origin

const api = axios.create({
  baseURL: apiBaseUrl,
  timeout: API_TIMEOUT_MS,
})

export function getApiStatus() {
  return api.get('/api/gauges/status')
}

export function getGaugeSheets() {
  return api.get('/api/gauges/sheets')
}

export function searchGauge(type, id, description) {
  return api.get('/api/gauges/search', {
    params: {
      type,
      id: id || undefined,
      description: description || undefined,
    },
  })
}
