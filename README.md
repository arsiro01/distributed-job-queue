# Distributed Job Queue System

A distributed, fault-tolerant job queue built with **Spring Boot**, **Redis**, and **Java virtual threads**. Supports priority scheduling, automatic retries with exponential backoff, distributed locking across multiple workers/instances, and dead-letter handling for permanently failed jobs.

## Features

- **Priority scheduling** — jobs are ordered using a Redis Sorted Set, scored by priority and submission time.
- **Fault tolerance** — failed jobs are automatically retried with exponential backoff up to a configurable max, then moved to a dead-letter queue (DLQ).
- **Distributed locking** — Redisson (`RLock`) ensures only one worker, even across multiple app instances, processes a given job at a time.
- **High concurrency** — worker pool runs on Java 21 virtual threads (`Executors.newVirtualThreadPerTaskExecutor()`), allowing many lightweight concurrent workers without the overhead of platform threads.
- **Horizontally scalable** — run multiple instances of the app against the same Redis; locking prevents double-processing.
- **Tested at scale** — supports 1000+ queued jobs across multiple concurrent workers.

## Tech Stack

| Component | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot |
| Queue / Storage | Redis (Sorted Set + Hash) |
| Distributed Locking | Redisson |
| Concurrency | Java Virtual Threads |
| Build Tool | Maven |

## Architecture

```
                ┌─────────────┐
   POST /jobs → │ JobController│
                └──────┬──────┘
                       │ enqueue()
                       ▼
              ┌─────────────────┐
              │  Redis Sorted Set │  (priority queue)
              │  Redis Hash       │  (job records)
              └─────────┬────────┘
                         │ dequeue()
        ┌────────────────┼────────────────┐
        ▼                ▼                ▼
   Worker (vthread) Worker (vthread) Worker (vthread)
        │                │                │
        └──── DistributedLockService (Redisson RLock) ────┘
                         │
              success ───┴─── failure
                │                │
         markCompleted()   attempts < maxRetries?
                            │              │
                          yes             no
                            │              │
                  requeueWithBackoff()  moveToDeadLetter()
```

Each job's lifecycle: `QUEUED → PROCESSING → COMPLETED` or `QUEUED → PROCESSING → QUEUED (retry) → ... → DEAD_LETTER`.

## Prerequisites

- Java 21+
- Maven
- Docker (for running Redis locally)

## Setup & Run

### 1. Start Redis
```bash
docker run -d --name jobqueue-redis -p 6379:6379 redis:7
```

### 2. Build the project
```bash
mvn clean install
```

### 3. Run the application
```bash
mvn spring-boot:run
```

On startup you should see:
```
Started 8 virtual-thread workers
```

## Configuration

Settings are in `src/main/resources/application.yml`:

```yaml
jobqueue:
  worker-count: 8          # number of virtual-thread workers
  max-retries: 3           # retry attempts before moving to DLQ
  base-backoff-ms: 500     # base delay for exponential backoff
  poll-interval-ms: 200    # how often idle workers poll the queue
```

## API

### Submit a job
```bash
curl -X POST localhost:8080/jobs \
  -H "Content-Type: application/json" \
  -d '{"payload":"send-email","priority":5}'
```
Lower `priority` value = higher priority (processed first).

**Response**
```json
{
  "id": "a1b2c3d4-...",
  "payload": "send-email",
  "priority": 5,
  "attempts": 0,
  "maxRetries": 3,
  "status": "QUEUED",
  "createdAt": 1737360000000
}
```

### Check queue size
```bash
curl localhost:8080/jobs/queue-size
```

## Load Testing

Submit 1000 jobs:
```bash
for i in $(seq 1 1000); do
  curl -s -X POST localhost:8080/jobs \
    -H "Content-Type: application/json" \
    -d "{\"payload\":\"job-$i\",\"priority\":$((RANDOM % 5))}" > /dev/null
done
```

Watch the queue drain:
```bash
watch -n 1 curl -s localhost:8080/jobs/queue-size
```

## Running Multiple Worker Instances

To simulate a distributed cluster, run a second instance on another port against the same Redis:
```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
```
Both instances pull from the same queue; `DistributedLockService` guarantees a job is only processed by one of them at a time.

## Project Structure

```
src/main/java/com/example/jobqueue/
├── JobQueueApplication.java        # entry point
├── model/
│   ├── Job.java                    # job data model
│   └── JobStatus.java              # QUEUED, PROCESSING, COMPLETED, FAILED, DEAD_LETTER
├── config/
│   ├── RedisConfig.java            # RedisTemplate<String, String> bean
│   └── VirtualThreadConfig.java    # virtual thread executor bean
├── service/
│   ├── JobQueueService.java        # enqueue/dequeue/retry/DLQ logic (Redis sorted set + hash)
│   └── DistributedLockService.java # Redisson-based per-job locking
├── worker/
│   ├── JobWorkerPool.java          # worker loop: dequeue → lock → process → retry/complete
│   └── JobProcessor.java           # actual job execution logic (replace with real work)
└── controller/
    └── JobController.java          # REST API: submit jobs, check queue size
```

## Notes

- `JobProcessor.execute()` currently simulates work with a random ~30% failure rate, to demonstrate the retry/backoff/DLQ flow. Replace its contents with real business logic (e.g. sending an email, calling an external API, processing a file).
- Job records are serialized to/from JSON manually via Jackson's `ObjectMapper` and stored as plain strings in Redis, avoiding the type-erasure issues that come with Redis's built-in generic JSON serializers.

## Stopping

```bash
# Ctrl+C in the app terminal, then:
docker stop jobqueue-redis
docker rm jobqueue-redis
```
