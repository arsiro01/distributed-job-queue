package com.example.jobqueue.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Job implements Serializable {
    private String id;
    private String payload;
    private int priority;        // lower number = higher priority
    private int attempts;
    private int maxRetries;
    private JobStatus status;
    private long createdAt;
    private long lastAttemptAt;

    public static Job of(String payload, int priority, int maxRetries) {
        return Job.builder()
                .id(UUID.randomUUID().toString())
                .payload(payload)
                .priority(priority)
                .attempts(0)
                .maxRetries(maxRetries)
                .status(JobStatus.QUEUED)
                .createdAt(System.currentTimeMillis())
                .build();
    }
}