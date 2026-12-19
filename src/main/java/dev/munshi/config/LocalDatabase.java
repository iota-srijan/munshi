package dev.munshi.config;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.postgresql.ds.PGSimpleDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;

/**
 * Starts a real PostgreSQL together with the app, so a local run needs no installation. The data stays in the home
 * folder: synced folders such as OneDrive corrupt live database files.
 */
@Configuration
@Profile("local")
public class LocalDatabase {

    private static final Logger log = LoggerFactory.getLogger(LocalDatabase.class);

    static final class Server implements AutoCloseable {
        private final EmbeddedPostgres started;

        /** If a previous run was killed, its database may still be running. Then that one is used. */
        Server(int port, Path folder, boolean temporary) throws IOException {
            if (answers(port)) {
                started = null;
                return;
            }
            EmbeddedPostgres.Builder builder = EmbeddedPostgres.builder().setPort(port);
            if (!temporary) {
                Files.createDirectories(folder);
                builder.setDataDirectory(folder).setCleanDataDirectory(false);
            }
            started = builder.start();
        }

        private static boolean answers(int port) {
            PGSimpleDataSource source = new PGSimpleDataSource();
            source.setUrl("jdbc:postgresql://localhost:" + port + "/postgres");
            source.setUser("postgres");
            source.setLoginTimeout(2);
            try (var ignored = source.getConnection()) {
                log.info("Using the PostgreSQL that is already running on port {}", port);
                return true;
            } catch (SQLException e) {
                return false;
            }
        }

        @Override
        public void close() throws IOException {
            if (started != null) {
                started.close();
            }
        }
    }

    @Bean
    Server localPostgres(@Value("${munshi.local-db.port}") int port, @Value("${munshi.local-db.folder}") Path folder,
                         @Value("${munshi.local-db.temporary:false}") boolean temporary) throws IOException {
        return new Server(port, folder, temporary);
    }

    @Bean
    DataSource dataSource(Server server, @Value("${munshi.local-db.port}") int port) {
        return DataSourceBuilder.create().url("jdbc:postgresql://localhost:" + port + "/postgres").username("postgres").password("").build();
    }
}
