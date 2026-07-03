import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../api/client'
import type { Job } from '../types'

interface PageResponse<T> { content: T[]; totalElements: number }

export function useJobs(queueId: string | undefined, status?: string) {
  return useQuery({
    queryKey: ['jobs', queueId, status],
    queryFn: async () =>
      (await apiClient.get<PageResponse<Job>>('/jobs', { params: { queueId, status } })).data,
    enabled: !!queueId,
  })
}
