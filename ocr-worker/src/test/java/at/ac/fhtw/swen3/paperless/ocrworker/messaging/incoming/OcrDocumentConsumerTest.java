package at.ac.fhtw.swen3.paperless.ocrworker.messaging.incoming;

import at.ac.fhtw.swen3.paperless.ocrworker.config.RabbitMqConfig;
import at.ac.fhtw.swen3.paperless.ocrworker.messaging.outgoing.OcrResultMessage;
import at.ac.fhtw.swen3.paperless.ocrworker.messaging.outgoing.OcrResultProducer;
import at.ac.fhtw.swen3.paperless.ocrworker.service.OcrService;
import io.minio.DownloadObjectArgs;
import io.minio.MinioClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.io.File;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OcrDocumentConsumerTest {

    @Mock
    private OcrService ocrService;

    @Mock
    private OcrResultProducer ocrResultProducer;

    @Mock
    private MinioClient minioClient;

    @Mock
    private RabbitTemplate rabbitTemplate;

    private OcrDocumentConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new OcrDocumentConsumer(ocrService, ocrResultProducer, minioClient, rabbitTemplate);
    }

    @Test
    void downloadsDocumentFromMinio() throws Exception {
        when(ocrService.extractText(any(File.class))).thenReturn("Document text");

        consumer.receiveDocument(new OcrDocumentMessage(987654321L, "report.pdf"));

        ArgumentCaptor<DownloadObjectArgs> arguments = ArgumentCaptor.forClass(DownloadObjectArgs.class);
        verify(minioClient).downloadObject(arguments.capture());
        assertThat(arguments.getValue().bucket()).isEqualTo("documents");
        assertThat(arguments.getValue().object()).isEqualTo("987654321");
    }

    @Test
    void publishesOcrResultAfterProcessing() throws Exception {
        when(ocrService.extractText(any(File.class))).thenReturn("Document text");

        consumer.receiveDocument(new OcrDocumentMessage(987654321L, "report.pdf"));

        verify(ocrResultProducer).sendResult(
                new OcrResultMessage(987654321L, "report.pdf", "Document text")
        );
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void doesNotPublishResultWhenOcrFails() throws Exception {
        when(ocrService.extractText(any(File.class))).thenThrow(new IllegalStateException("OCR failed"));

        assertThrows(
                IllegalStateException.class,
                () -> consumer.receiveDocument(new OcrDocumentMessage(987654321L, "report.pdf"))
        );

        verify(ocrResultProducer, never()).sendResult(any(OcrResultMessage.class));
        verifyNoInteractions(rabbitTemplate);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void sendsEmptyOcrDocumentForCleanup(String text) throws Exception {
        when(ocrService.extractText(any(File.class))).thenReturn(text);

        consumer.receiveDocument(new OcrDocumentMessage(987654321L, "report.pdf"));

        verify(rabbitTemplate).convertAndSend(RabbitMqConfig.EMPTY_OCR_QUEUE, 987654321L);
        verify(ocrResultProducer, never()).sendResult(any(OcrResultMessage.class));
    }
}
