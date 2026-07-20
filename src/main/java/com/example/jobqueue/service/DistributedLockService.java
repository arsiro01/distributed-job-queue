package com.example.jobqueue.service;

import lombok.RequiredArgsConstructor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class DistributedLockService {

    private final RedissonClient redissonClient;

    /**
     * Tries to acquire a lock for a given job so only one worker
     * (across the whole cluster) processes it at a time.
     */
    public boolean tryLock(String jobId, long waitMs, long leaseMs) {
        RLock lock = redissonClient.getLock("lock:job:" + jobId);
        try {
            return lock.tryLock(waitMs, leaseMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public void unlock(String jobId) {
        RLock lock = redissonClient.getLock("lock:job:" + jobId);
        if (lock.isHeldByCurrentThread()) {
            lock.unlock();
        }
    }
}