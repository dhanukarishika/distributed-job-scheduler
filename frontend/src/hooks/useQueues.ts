import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../api/client'
import type { Queue, QueueStats } from '../types'

export function useQueues() {
  return useQuery({
    queryKey: ['queues'],
    queryFn: async () => (await apiClient.get<Queue[]>('/queues')).data,
  })
}

export function useQueueStats(queueId: string | undefined) {
  return useQuery({
    queryKey: ['queue-stats', queueId],
    queryFn: async () => (await apiClient.get<QueueStats>(`/queues/${queueId}/stats`)).data,
    enabled: !!queueId,
  })
}
