package com.docassistant.ingestion;

import com.docassistant.config.AppProperties;
import com.docassistant.entity.DocumentStatus;
import com.docassistant.ingestion.IngestionJobRepository.ClaimedJob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;


@Component
public class IngestionWorker {

    private static final Logger log = LoggerFactory.getLogger(IngestionWorker.class);

    private final IngestionJobRepository jobs;
    private final IngestionPipeline pipeline;
    private final DocumentProgressService progress;
    private final ThreadPoolTaskExecutor executor;
    private final Semaphore permits;
    private final int maxAttempts;
    private final int staleMinutes;
    private final String workerId = "worker-" + UUID.randomUUID().toString().substring(0, 8);

    public IngestionWorker(IngestionJobRepository jobs, IngestionPipeline pipeline, DocumentProgressService progress,
                           @Qualifier("ingestionExecutor") ThreadPoolTaskExecutor executor, AppProperties props) {
        this.jobs = jobs;
        this.pipeline = pipeline;
        this.progress = progress;
        this.executor = executor;
        this.permits = new Semaphore(Math.max(1, props.ingestion().concurrency()));
        this.maxAttempts = props.ingestion().maxAttempts();
        this.staleMinutes = props.ingestion().staleMinutes();
    }

    @Scheduled(fixedDelayString = "${app.ingestion.poll-ms:2000}")
    public void poll() {
        try {
            jobs.requeueStale(staleMinutes, maxAttempts);
            jobs.failOrphanedDocuments();

            while (permits.tryAcquire()) {
                Optional<ClaimedJob> claimed = jobs.claimNext(workerId);
                if (claimed.isEmpty()) {
                    permits.release();
                    return;
                }
                ClaimedJob job = claimed.get();
                try {
                    executor.execute(() -> run(job));
                } catch (RuntimeException e) {
                    permits.release();
                    jobs.retryLater(job.id(), "Executor rejected the job", 5);
                }
            }
        } catch (Exception e) {
            log.error("Ingestion poll failed", e);
        }
    }

    private void run(ClaimedJob job) {
        try {
            pipeline.process(job.documentId());
            jobs.markDone(job.id());
        } catch (PermanentIngestionException e) {
            fail(job, e.getMessage());
        } catch (Exception e) {
            String message = message(e);
            log.warn("Ingestion attempt {} failed for document {}: {}", job.attempts(), job.documentId(), message);
            if (job.attempts() >= maxAttempts) {
                fail(job, message);
            } else {
                jobs.retryLater(job.id(), message, 15 * job.attempts());
                progress.update(job.documentId(), DocumentStatus.QUEUED, 0, "Retrying after error: " + message);
            }
        } finally {
            permits.release();
        }
    }

    private void fail(ClaimedJob job, String message) {
        jobs.markFailed(job.id(), message);
        progress.update(job.documentId(), DocumentStatus.FAILED, 0, message);
    }

    private static String message(Exception e) {
        String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return m.length() > 900 ? m.substring(0, 900) : m;
    }
}
