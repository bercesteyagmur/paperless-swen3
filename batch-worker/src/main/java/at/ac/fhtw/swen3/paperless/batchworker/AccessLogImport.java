package at.ac.fhtw.swen3.paperless.batchworker;

import at.ac.fhtw.swen3.paperless.batchworker.AccessLogXmlReader.AccessEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.xml.sax.SAXException;

import javax.sql.DataSource;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Component
class AccessLogImport {

    private static final Logger logger = LoggerFactory.getLogger(AccessLogImport.class);
    private static final String INSERT_EVENT = """
            INSERT INTO external_access_logs (source_system, event_id, occurred_at, document_ref, action)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (source_system, event_id) DO NOTHING
            """;

    private final AccessLogXmlReader xmlReader;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Path inputFolder;
    private final Path archiveFolder;
    private final String filenamePattern;
    private final ZoneId timeZone;

    AccessLogImport(AccessLogXmlReader xmlReader, JdbcTemplate jdbc, DataSource dataSource,
                    @Value("${batch.input-folder}") Path inputFolder,
                    @Value("${batch.archive-folder}") Path archiveFolder,
                    @Value("${batch.filename-pattern}") String filenamePattern,
                    @Value("${batch.time-zone}") String timeZone) {
        this.xmlReader = xmlReader;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(new JdbcTransactionManager(dataSource));

        //commit each files rows before moving that file to the archive
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.inputFolder = inputFolder;
        this.archiveFolder = archiveFolder;
        this.filenamePattern = filenamePattern;
        this.timeZone = ZoneId.of(timeZone);
    }

    void run() throws IOException, ParserConfigurationException, InterruptedException {
        Files.createDirectories(inputFolder);
        Files.createDirectories(archiveFolder);
        Path dailyArchiveFolder = archiveFolder.resolve(LocalDate.now(timeZone).toString());
        if (Files.isSameFile(inputFolder, archiveFolder)
                || (Files.exists(dailyArchiveFolder) && Files.isSameFile(inputFolder, dailyArchiveFolder))) {
            throw new IllegalStateException("Batch input and archive folders must be different");
        }

        try (var files = Files.newDirectoryStream(inputFolder, filenamePattern)) {
            for (Path file : files) {
                if (Files.isRegularFile(file)) {
                    importFile(file, dailyArchiveFolder);
                }
            }
        }
    }

    private void importFile(Path file, Path dailyArchiveFolder)
            throws IOException, ParserConfigurationException, InterruptedException {
        List<AccessEvent> events;
        //1.READ
        try {
            events = xmlReader.readEvents(file);
        } catch (SAXException | IllegalArgumentException | DateTimeException exception) {
            logger.warn("Skipping invalid XML file {}: {}", file.getFileName(), exception.getMessage());
            return;
        }

        //2.SAVE
        try {
            saveEvents(events);
        } catch (RuntimeException exception) {
            if (!isConnectionFailure(exception)) {
                throw exception;
            }
            logger.warn("PostgreSQL connection failed while importing {}. Retrying once.", file.getFileName());
            Thread.sleep(Duration.ofSeconds(2));
            saveEvents(events);
        }

        //3.ARCHIVE()
        Files.createDirectories(dailyArchiveFolder);
        Path archiveFile = dailyArchiveFolder.resolve(file.getFileName());
        if (Files.exists(archiveFile)) {
            archiveFile = dailyArchiveFolder.resolve(UUID.randomUUID() + "-" + file.getFileName());
        }
        Files.move(file, archiveFile);
        logger.info("Processed {} access events from {} and archived the file", events.size(), file.getFileName());
    }

    private void saveEvents(List<AccessEvent> events) {
        transaction.executeWithoutResult(status -> {
            for (AccessEvent event : events) {
                jdbc.update(INSERT_EVENT, event.source(), event.id(), event.timestamp(),
                        event.documentRef(), event.action());
            }
        });
    }

    private boolean isConnectionFailure(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof CannotGetJdbcConnectionException
                    || cause instanceof SQLTransientConnectionException
                    || cause instanceof SQLException sql && sql.getSQLState() != null
                    && sql.getSQLState().startsWith("08")) {
                return true;
            }
        }
        return false;
    }
}
