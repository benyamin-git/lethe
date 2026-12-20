package dev.benyamin.lethe.data.download

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Job

/** Cancels active per-item pipelines without stopping the queue worker. */
@Singleton
class DownloadActiveJobs @Inject constructor() {

    private val jobs = LinkedHashMap<String, Job>()

    fun register(id: String, job: Job) = synchronized(this) {
        jobs[id] = job
    }

    fun unregister(id: String) = synchronized(this) {
        jobs.remove(id)
    }

    fun cancel(id: String): Boolean {
        val job = synchronized(this) { jobs[id] } ?: return false
        job.cancel()
        return true
    }

    fun cancelAll() {
        val active = synchronized(this) { jobs.values.toList() }
        active.forEach { job -> job.cancel() }
    }
}
