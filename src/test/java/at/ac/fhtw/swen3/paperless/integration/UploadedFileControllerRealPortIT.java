package at.ac.fhtw.swen3.paperless.integration;

import at.ac.fhtw.swen3.paperless.config.RabbitMqConfig;
import at.ac.fhtw.swen3.paperless.dal.entity.UploadedFile;
import at.ac.fhtw.swen3.paperless.dal.repository.UploadedFileRepository;
import at.ac.fhtw.swen3.paperless.dto.UploadedFileResponse;
import at.ac.fhtw.swen3.paperless.messaging.OcrDocumentMessage;
import io.minio.MinioClient;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class UploadedFileControllerRealPortIT {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    static ElasticsearchContainer elasticsearch =
            new ElasticsearchContainer("docker.elastic.co/elasticsearch/elasticsearch:9.4.1")
                    .withEnv("xpack.security.enabled", "false")
                    .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m");

    @Container
    static MinIOContainer minio = new MinIOContainer(
            DockerImageName.parse("dappros/minio:RELEASE.2025-09-07T16-13-09Z")
                    .asCompatibleSubstituteFor("minio/minio"));

    @Container
    static RabbitMQContainer rabbitmq = new RabbitMQContainer("rabbitmq:4-management");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.elasticsearch.uris", () -> "http://" + elasticsearch.getHttpHostAddress());
        registry.add("minio.url", minio::getS3URL);
        registry.add("minio.user", minio::getUserName);
        registry.add("minio.password", minio::getPassword);
        registry.add("spring.rabbitmq.host", rabbitmq::getHost);
        registry.add("spring.rabbitmq.port", rabbitmq::getAmqpPort);
        registry.add("spring.rabbitmq.username", rabbitmq::getAdminUsername);
        registry.add("spring.rabbitmq.password", rabbitmq::getAdminPassword);
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UploadedFileRepository uploadedFileRepository;

    @Autowired
    private MinioClient minioClient;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Test
    void getFileById_ViaRealHttpStack() {
        UploadedFile file = uploadedFileRepository.save(UploadedFile.builder()
                .originalFileName("invoice.pdf")
                .fileType("application/pdf")
                .uploadedAt(LocalDateTime.now())
                .build());

        ResponseEntity<UploadedFileResponse> response = restTemplate
                .getForEntity("/api/files/" + file.getId(), UploadedFileResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getOriginalFileName()).isEqualTo("invoice.pdf");
    }

    @Test
    void uploadDocument_isStoredInDbAndMinioAndSentToOcr() throws Exception {
        ResponseEntity<UploadedFileResponse> response = uploadPdf("contract.pdf");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        Long id = response.getBody().getId();

        assertThat(uploadedFileRepository.findById(id)).isPresent();

        StatObjectResponse storedFile = minioClient.statObject(
                StatObjectArgs.builder().bucket("documents").object(id.toString()).build());
        assertThat(storedFile.size()).isGreaterThan(0);

        OcrDocumentMessage message = rabbitTemplate.receiveAndConvert(
                RabbitMqConfig.OCR_QUEUE, 5000, new ParameterizedTypeReference<OcrDocumentMessage>() {});
        assertThat(message).isNotNull();
        assertThat(message.documentId()).isEqualTo(id);
    }

    private ResponseEntity<UploadedFileResponse> uploadPdf(String fileName) {
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(MediaType.APPLICATION_PDF);
        fileHeaders.setContentDispositionFormData("file", fileName);
        HttpEntity<ClassPathResource> filePart =
                new HttpEntity<>(new ClassPathResource("sample-document.pdf"), fileHeaders);

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", filePart);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        return restTemplate.postForEntity("/api/files", new HttpEntity<>(body, headers), UploadedFileResponse.class);
    }
}
