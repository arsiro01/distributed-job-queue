package com.example.jobqueue.worker;

import com.example.jobqueue.model.Job;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

@Component
public class JobProcessor {

    /** Replace this with real job logic. Throws to simulate failure. */
    public void execute(Job job) throws Exception {
        Thread.sleep(100); // simulate work
        if (ThreadLocalRandom.current().nextInt(10) < 3) {
            throw new RuntimeException("Simulated transient failure for job " + job.getId());
        }
    }
}