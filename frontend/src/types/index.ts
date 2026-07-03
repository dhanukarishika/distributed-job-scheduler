export type JobStatus =
  | 'SCHEDULED' | 'QUEUED' | 'CLAIMED' | 'RUNNING'
  | 'COMPLETED' | 'FAILED' | 'RETRYING' | 'DEAD_LETTERED' | 'CANCELLED'

export interface Queue {
  id: string
  name: string
  isPaused: boolean
  maxConcurrency: number
  defaultPriority: number
}

export interface Job {
  id: string
  jobType: string
  status: JobStatus
  priority: number
  attemptCount: number
  maxAttempts: number
  scheduledAt: string
  createdAt: string
}

export interface Worker {
  id: string
  name: string
  hostname: string
  status: 'ONLINE' | 'OFFLINE' | 'DRAINING'
  concurrency: number
  lastHeartbeatAt: string
}

export interface QueueStats {
  queued: number
  running: number
  completed: number
  failed: number
  deadLettered: number
}
