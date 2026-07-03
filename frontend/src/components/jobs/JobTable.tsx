import { useJobs } from '../../hooks/useJobs'
import { apiClient } from '../../api/client'
import { useQueryClient } from '@tanstack/react-query'
import type { JobStatus } from '../../types'

const STATUS_STYLES: Record<JobStatus, string> = {
  QUEUED: 'bg-blue-500/15 text-blue-400', SCHEDULED: 'bg-gray-500/15 text-gray-400',
  CLAIMED: 'bg-cyan-500/15 text-cyan-400', RUNNING: 'bg-emerald-500/15 text-emerald-400',
  COMPLETED: 'bg-gray-500/15 text-gray-400', FAILED: 'bg-red-500/15 text-red-400',
  RETRYING: 'bg-amber-500/15 text-amber-400', DEAD_LETTERED: 'bg-purple-500/15 text-purple-400',
  CANCELLED: 'bg-gray-500/15 text-gray-500',
}

export function JobTable({ queueId, status }: { queueId?: string; status?: string }) {
  const { data, isLoading } = useJobs(queueId, status)
  const queryClient = useQueryClient()

  const retry = async (id: string) => {
    await apiClient.post(`/jobs/${id}/retry`)
    queryClient.invalidateQueries({ queryKey: ['jobs'] })
  }

  if (isLoading) return <div className="text-gray-500 text-sm p-4">Loading jobs…</div>
  if (!data?.content.length) return <div className="text-gray-500 text-sm p-4">No jobs to show.</div>

  return (
    <table className="w-full text-sm">
      <thead>
        <tr className="text-left text-gray-500 border-b border-border">
          <th className="py-2 font-normal">ID</th>
          <th className="font-normal">Type</th>
          <th className="font-normal">Status</th>
          <th className="font-normal">Attempts</th>
          <th className="font-normal">Scheduled</th>
          <th className="font-normal"></th>
        </tr>
      </thead>
      <tbody>
        {data.content.map((job) => (
          <tr key={job.id} className="border-b border-border/50 hover:bg-surface/50">
            <td className="py-2 font-mono text-xs text-gray-500">{job.id.slice(0, 8)}</td>
            <td>{job.jobType}</td>
            <td><span className={`px-2 py-0.5 rounded-full text-xs ${STATUS_STYLES[job.status]}`}>{job.status}</span></td>
            <td>{job.attemptCount}/{job.maxAttempts}</td>
            <td className="text-gray-500 text-xs">{new Date(job.scheduledAt).toLocaleString()}</td>
            <td>
              {(job.status === 'FAILED' || job.status === 'DEAD_LETTERED') && (
                <button onClick={() => retry(job.id)} className="text-xs text-accent hover:underline">
                  Retry
                </button>
              )}
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}
