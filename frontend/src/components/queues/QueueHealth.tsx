import { useQueueStats } from '../../hooks/useQueues'

const STAT_COLORS: Record<string, string> = {
  queued: 'text-blue-400', running: 'text-emerald-400', completed: 'text-gray-400',
  failed: 'text-red-400', deadLettered: 'text-purple-400',
}

export function QueueHealth({ queueId }: { queueId?: string }) {
  const { data: stats } = useQueueStats(queueId)
  if (!stats) return null

  return (
    <div className="grid grid-cols-5 gap-3">
      {Object.entries(stats).map(([key, value]) => (
        <div key={key} className="bg-surface border border-border rounded-xl p-4">
          <div className={`text-2xl font-semibold ${STAT_COLORS[key] || 'text-gray-200'}`}>{value}</div>
          <div className="text-xs text-gray-500 mt-1 capitalize">{key.replace(/([A-Z])/g, ' $1')}</div>
        </div>
      ))}
    </div>
  )
}
