package at.ac.fhtw.swen3.paperless.ocrworker.config;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMqConfig {

    public static final String OCR_QUEUE = "ocr.documents";
    public static final String OCR_RESULT_QUEUE = "ocr.results";
    public static final String PROCESSING_DEAD_LETTER_QUEUE = "processing.dead-letter";
    public static final String EMPTY_OCR_QUEUE = "ocr.empty-text";

    @Bean
    public Queue ocrQueue() {
        return new Queue(OCR_QUEUE, true);
    }

    @Bean
    public Queue ocrResultQueue() {
        return new Queue(OCR_RESULT_QUEUE, true);
    }

    @Bean
    public Queue emptyOcrQueue() {
        return new Queue(EMPTY_OCR_QUEUE, true);
    }

    @Bean
    public Queue processingDeadLetterQueue() {
        return new Queue(PROCESSING_DEAD_LETTER_QUEUE, true);
    }

    @Bean
    public MessageConverter messageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
