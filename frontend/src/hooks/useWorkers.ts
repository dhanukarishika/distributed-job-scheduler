import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../api/client'
import type { Worker } from '../types'

export function useWorkers() {
  return useQuery({
    queryKey: ['workers'],
    queryFn: async () => (await apiClient.get<Worker[]>('/workers')).data,
  })
}
