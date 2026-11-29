package at.ac.fhtw.swen3.paperless.messaging;

import at.ac.fhtw.swen3.paperless.business.service.UploadedFileService;
import at.ac.fhtw.swen3.paperless.config.RabbitMqConfig;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EmptyOcrConsumer {

    private static final Logger logger = LoggerFactory.getLogger(EmptyOcrConsumer.class);
    private final UploadedFileService uploadedFileService;

    @RabbitListener(queues = RabbitMqConfig.EMPTY_OCR_QUEUE)
    public void removeDocumentWithoutText(Long documentId) {
        try {
            uploadedFileService.deleteFile(documentId);
        } catch (RuntimeException exception) {
            logger.warn("Could not remove document {} without OCR text", documentId, exception);
            throw exception;
        }
    }
}
