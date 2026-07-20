package com.example.jobqueue.worker;

import com.example.jobqueue.model.Job;
import com.example.jobqueue.model.JobStatus;
import com.example.jobqueue.service.DistributedLockService;
import com.example.jobqueue.service.JobQueueService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
@RequiredArgsConstructor
public class JobWorkerPool {

    private final ExecutorService virtualThreadExecutor;
    private final JobQueueService jobQueueService;
    private final DistributedLockService lockService;
    private final JobProcessor jobProcessor;

    @Value("${jobqueue.worker-count:8}")
    private int workerCount;

    @Value("${jobqueue.base-backoff-ms:500}")
    private long baseBackoffMs;

    @Value("${jobqueue.poll-interval-ms:200}")
    private long pollIntervalMs;

    private final AtomicBoolean running = new AtomicBoolean(true);

    @PostConstruct
    public void start() {
        for (int i = 0; i < workerCount; i++) {
            int workerId = i;
            virtualThreadExecutor.submit(() -> runWorkerLoop(workerId));
        }
        log.info("Started {} virtual-thread workers", workerCount);
    }

    private void runWorkerLoop(int workerId) {
        while (running.get()) {
            try {
                Job job = jobQueueService.dequeue();
                if (job == null) {
                    Thread.sleep(pollIntervalMs);
                    continue;
                }
                handleJob(job, workerId);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.error("Worker {} loop error", workerId, e);
            }
        }
    }

    private void handleJob(Job job, int workerId) {
        // Distributed lock: prevents two workers/instances double-processing
        boolean acquired = lockService.tryLock(job.getId(), 2000, 10000);
        if (!acquired) {
            // someone else has it — requeue immediately, no penalty
            jobQueueService.requeueWithBackoff(job, 0);
            return;
        }
        try {
            job.setStatus(JobStatus.PROCESSING);
            job.setAttempts(job.getAttempts() + 1);
            job.setLastAttemptAt(System.currentTimeMillis());

            jobProcessor.execute(job);

            jobQueueService.markCompleted(job);
            log.info("Worker {} completed job {} (attempt {})", workerId, job.getId(), job.getAttempts());

        } catch (Exception ex) {
            handleFailure(job, workerId, ex);
        } finally {
            lockService.unlock(job.getId());
        }
    }

    private void handleFailure(Job job, int workerId, Exception ex) {
        if (job.getAttempts() >= job.getMaxRetries()) {
            job.setStatus(JobStatus.DEAD_LETTER);
            jobQueueService.moveToDeadLetter(job);
            log.warn("Worker {} moved job {} to DLQ after {} attempts: {}",
                    workerId, job.getId(), job.getAttempts(), ex.getMessage());
        } else {
            job.setStatus(JobStatus.QUEUED);
            long backoff = baseBackoffMs * (long) Math.pow(2, job.getAttempts() - 1); // exponential backoff
            jobQueueService.requeueWithBackoff(job, backoff);
            log.info("Worker {} requeued job {} (attempt {}) after {}ms backoff: {}",
                    workerId, job.getId(), job.getAttempts(), backoff, ex.getMessage());
        }
    }

    @PreDestroy
    public void stop() {
        running.set(false);
    }
}