package at.ac.fhtw.swen3.paperless.batchworker;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class BatchWorkerApplication {

    public static void main(String[] args) {
        SpringApplication.run(BatchWorkerApplication.class, args);
    }

    @Bean
    Job accessLogImportJob(JobRepository jobRepository, AccessLogImport accessLogImport) {
        var importStep = new StepBuilder("importAccessLogs", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    accessLogImport.run();
                    return RepeatStatus.FINISHED;
                }, new ResourcelessTransactionManager())
                .build();

        return new JobBuilder("accessLogImportJob", jobRepository)
                .start(importStep)
                .build();
    }
}
