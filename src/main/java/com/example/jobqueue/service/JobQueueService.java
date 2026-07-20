package com.example.jobqueue.service;

import com.example.jobqueue.model.Job;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
@RequiredArgsConstructor
public class JobQueueService {

    private static final String QUEUE_KEY = "jobqueue:pending";
    private static final String JOB_HASH_KEY = "jobqueue:jobs";
    private static final String DLQ_KEY = "jobqueue:dlq";

    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @SneakyThrows
    public void enqueue(Job job) {
        double score = job.getPriority() * 1_000_000_000.0 + job.getCreatedAt();
        String json = objectMapper.writeValueAsString(job);
        redisTemplate.opsForHash().put(JOB_HASH_KEY, job.getId(), json);
        redisTemplate.opsForZSet().add(QUEUE_KEY, json, score);
    }

    @SneakyThrows
    public Job dequeue() {
        Set<ZSetOperations.TypedTuple<String>> result =
                redisTemplate.opsForZSet().popMin(QUEUE_KEY, 1);
        if (result == null || result.isEmpty()) return null;
        ZSetOperations.TypedTuple<String> tuple = result.iterator().next();
        String json = tuple.getValue();
        if (json == null) return null;
        return objectMapper.readValue(json, Job.class);
    }

    @SneakyThrows
    public void requeueWithBackoff(Job job, long delayMs) {
        double score = System.currentTimeMillis() + delayMs
                + job.getPriority() * 1_000_000_000.0;
        String json = objectMapper.writeValueAsString(job);
        redisTemplate.opsForHash().put(JOB_HASH_KEY, job.getId(), json);
        redisTemplate.opsForZSet().add(QUEUE_KEY, json, score);
    }

    @SneakyThrows
    public void moveToDeadLetter(Job job) {
        job.setStatus(com.example.jobqueue.model.JobStatus.DEAD_LETTER);
        String json = objectMapper.writeValueAsString(job);
        redisTemplate.opsForHash().put(JOB_HASH_KEY, job.getId(), json);
        redisTemplate.opsForZSet().add(DLQ_KEY, json, System.currentTimeMillis());
    }

    @SneakyThrows
    public void markCompleted(Job job) {
        job.setStatus(com.example.jobqueue.model.JobStatus.COMPLETED);
        String json = objectMapper.writeValueAsString(job);
        redisTemplate.opsForHash().put(JOB_HASH_KEY, job.getId(), json);
    }

    public Long queueSize() {
        return redisTemplate.opsForZSet().zCard(QUEUE_KEY);
    }
}