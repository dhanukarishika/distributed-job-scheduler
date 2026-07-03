import { useQueues } from '../../hooks/useQueues'
import type { Queue } from '../../types'

export function QueueList({ selected, onSelect }: { selected?: string; onSelect: (id: string) => void }) {
  const { data: queues, isLoading } = useQueues()

  if (isLoading) return <div className="text-gray-500 text-sm">Loading queues…</div>

  return (
    <div className="space-y-1">
      {queues?.map((q: Queue) => (
        <button
          key={q.id}
          onClick={() => onSelect(q.id)}
          className={`w-full text-left px-3 py-2 rounded-lg text-sm flex items-center justify-between transition
            ${selected === q.id ? 'bg-accent/20 text-accent border border-accent/40' : 'hover:bg-surface border border-transparent'}`}
        >
          <span>{q.name}</span>
          {q.isPaused && <span className="text-xs text-amber-400">paused</span>}
        </button>
      ))}
    </div>
  )
}
