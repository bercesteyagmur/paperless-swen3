package at.ac.fhtw.swen3.paperless.batchworker;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
class AccessLogSchedule {

    private final JobOperator jobOperator;
    private final Job accessLogImportJob;

    AccessLogSchedule(JobOperator jobOperator, Job accessLogImportJob) {
        this.jobOperator = jobOperator;
        this.accessLogImportJob = accessLogImportJob;
    }

    @Scheduled(cron = "${batch.cron}", zone = "${batch.time-zone}")
    void startImport() throws Exception {
        var parameters = new JobParametersBuilder()
                .addString("startedAt", Instant.now().toString())
                .toJobParameters();
        jobOperator.start(accessLogImportJob, parameters);
    }
}
