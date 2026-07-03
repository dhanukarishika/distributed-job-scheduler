import { useWorkers } from '../../hooks/useWorkers'

export function WorkerStatus() {
  const { data: workers } = useWorkers()
  if (!workers) return null

  return (
    <div className="space-y-2">
      {workers.map((w) => (
        <div key={w.id} className="flex items-center justify-between bg-surface border border-border rounded-lg px-3 py-2 text-sm">
          <div className="flex items-center gap-2">
            <span className={`w-2 h-2 rounded-full ${w.status === 'ONLINE' ? 'bg-emerald-400' : 'bg-gray-600'}`} />
            {w.name}
          </div>
          <span className="text-xs text-gray-500">concurrency {w.concurrency}</span>
        </div>
      ))}
    </div>
  )
}
