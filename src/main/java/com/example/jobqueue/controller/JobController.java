package com.example.jobqueue.controller;

import com.example.jobqueue.model.Job;
import com.example.jobqueue.service.JobQueueService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobQueueService jobQueueService;

    @Value("${jobqueue.max-retries:3}")
    private int defaultMaxRetries;

    @PostMapping
    public Job submit(@RequestBody SubmitJobRequest request) {
        Job job = Job.of(request.getPayload(), request.getPriority(), defaultMaxRetries);
        jobQueueService.enqueue(job);
        return job;
    }

    @GetMapping("/queue-size")
    public Long queueSize() {
        return jobQueueService.queueSize();
    }

    @Data
    public static class SubmitJobRequest {
        private String payload;
        private int priority; // lower = higher priority
    }
}