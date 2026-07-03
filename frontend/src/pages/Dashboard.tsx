import { useState } from 'react'
import { QueueList } from '../components/queues/QueueList'
import { QueueHealth } from '../components/queues/QueueHealth'
import { JobTable } from '../components/jobs/JobTable'
import { WorkerStatus } from '../components/workers/WorkerStatus'
import { apiClient } from '../api/client'
import { useQueryClient } from '@tanstack/react-query'

const TABS = ['All', 'Running', 'Failed', 'Completed', 'Dead Letter'] as const
const TAB_STATUS: Record<typeof TABS[number], string | undefined> = {
  'All': undefined, 'Running': 'RUNNING', 'Failed': 'FAILED',
  'Completed': 'COMPLETED', 'Dead Letter': 'DEAD_LETTERED',
}

export default function Dashboard() {
  const [selectedQueue, setSelectedQueue] = useState<string>()
  const [tab, setTab] = useState<typeof TABS[number]>('All')
  const queryClient = useQueryClient()

  const togglePause = async (paused: boolean) => {
    if (!selectedQueue) return
    await apiClient.post(`/queues/${selectedQueue}/${paused ? 'resume' : 'pause'}`)
    queryClient.invalidateQueries({ queryKey: ['queues'] })
  }

  return (
    <div className="min-h-screen flex">
      <aside className="w-64 border-r border-border p-4">
        <h1 className="text-lg font-semibold mb-4 text-white">Job Scheduler</h1>
        <p className="text-xs text-gray-500 uppercase mb-2 tracking-wide">Queues</p>
        <QueueList selected={selectedQueue} onSelect={setSelectedQueue} />
        <p className="text-xs text-gray-500 uppercase mb-2 mt-6 tracking-wide">Workers</p>
        <WorkerStatus />
      </aside>

      <main className="flex-1 p-6 space-y-6">
        {selectedQueue ? (
          <>
            <div className="flex items-center justify-between">
              <h2 className="text-xl font-semibold">Queue Health</h2>
              <div className="space-x-2">
                <button onClick={() => togglePause(false)} className="px-3 py-1.5 text-sm rounded-lg bg-surface border border-border hover:border-accent">
                  Pause
                </button>
                <button onClick={() => togglePause(true)} className="px-3 py-1.5 text-sm rounded-lg bg-accent text-white hover:bg-accent/80">
                  Resume
                </button>
              </div>
            </div>
            <QueueHealth queueId={selectedQueue} />

            <div className="flex gap-1 border-b border-border">
              {TABS.map((t) => (
                <button key={t} onClick={() => setTab(t)}
                  className={`px-3 py-2 text-sm ${tab === t ? 'text-accent border-b-2 border-accent' : 'text-gray-500'}`}>
                  {t}
                </button>
              ))}
            </div>
            <div className="bg-surface border border-border rounded-xl p-2">
              <JobTable queueId={selectedQueue} status={TAB_STATUS[tab]} />
            </div>
          </>
        ) : (
          <div className="text-gray-500">Select a queue to view its health, jobs, and history.</div>
        )}
      </main>
    </div>
  )
}
