package at.ac.fhtw.swen3.paperless.integration;

import at.ac.fhtw.swen3.paperless.dto.UploadedFileResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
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
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@EnabledIfEnvironmentVariable(named = "GEMINI_API_KEY", matches = ".+")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.rabbitmq.listener.simple.auto-startup=true")
@AutoConfigureTestRestTemplate
class DocumentUploadUserStoryIT {

    static Network network = Network.newNetwork();

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
            .withNetwork(network);

    @Container
    @ServiceConnection
    static ElasticsearchContainer elasticsearch =
            new ElasticsearchContainer("docker.elastic.co/elasticsearch/elasticsearch:9.4.1")
                    .withEnv("xpack.security.enabled", "false")
                    .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m")
                    .withNetwork(network)
                    .withNetworkAliases("elasticsearch");

    @Container
    @ServiceConnection
    static RabbitMQContainer rabbitmq = new RabbitMQContainer("rabbitmq:4-management")
            .withAdminUser("paperless")
            .withAdminPassword("paperless")
            .withNetwork(network)
            .withNetworkAliases("rabbitmq");

    @Container
    static MinIOContainer minio = new MinIOContainer(
            DockerImageName.parse("dappros/minio:RELEASE.2025-09-07T16-13-09Z")
                    .asCompatibleSubstituteFor("minio/minio"))
            .withNetwork(network)
            .withNetworkAliases("minio");

    @Container
    static GenericContainer<?> ocrWorker = new GenericContainer<>(
            new ImageFromDockerfile("paperless-ocr-worker-test", false)
                    .withFileFromPath(".", Path.of("ocr-worker")))
            .withNetwork(network)
            .withEnv("RABBITMQ_HOST", "rabbitmq")
            .withEnv("MINIO_URL", "http://minio:9000")
            .dependsOn(rabbitmq, minio)
            .waitingFor(Wait.forLogMessage(".*Started OcrWorkerApplication.*", 1)
                    .withStartupTimeout(Duration.ofMinutes(5)));

    @Container
    static GenericContainer<?> genAiWorker = new GenericContainer<>(
            new ImageFromDockerfile("paperless-genai-worker-test", false)
                    .withFileFromPath(".", Path.of("genai-worker")))
            .withNetwork(network)
            .withEnv("RABBITMQ_HOST", "rabbitmq")
            .withEnv("ELASTICSEARCH_URL", "http://elasticsearch:9200")
            .withEnv("GEMINI_API_KEY", System.getenv().getOrDefault("GEMINI_API_KEY", ""))
            .dependsOn(rabbitmq, elasticsearch)
            .waitingFor(Wait.forLogMessage(".*Started GenAiWorkerApplication.*", 1)
                    .withStartupTimeout(Duration.ofMinutes(5)));

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("minio.url", minio::getS3URL);
        registry.add("minio.user", minio::getUserName);
        registry.add("minio.password", minio::getPassword);
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void uploadDocument_isProcessedByWorkersAndGetsSummary() {
        ResponseEntity<UploadedFileResponse> uploadResponse = uploadPdf("user-story.pdf");

        assertThat(uploadResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Long id = uploadResponse.getBody().getId();

        await()
                .atMost(Duration.ofMinutes(3))
                .pollInterval(Duration.ofSeconds(2))
                .untilAsserted(() -> {
                    ResponseEntity<UploadedFileResponse> getResponse =
                            restTemplate.getForEntity("/api/files/" + id, UploadedFileResponse.class);
                    assertThat(getResponse.getBody().getSummary()).isNotBlank();
                });

        ResponseEntity<String> searchResponse =
                restTemplate.getForEntity("/api/files/search?query=test", String.class);
        assertThat(searchResponse.getBody()).contains("user-story.pdf");
    }

    private ResponseEntity<UploadedFileResponse> uploadPdf(String fileName) {
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(MediaType.APPLICATION_PDF);
        fileHeaders.setContentDispositionFormData("file", fileName);

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new HttpEntity<>(new ClassPathResource("sample-document.pdf"), fileHeaders));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        return restTemplate.postForEntity("/api/files", new HttpEntity<>(body, headers), UploadedFileResponse.class);
    }
}
