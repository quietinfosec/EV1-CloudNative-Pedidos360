package cl.duoc.pedidos360.productos.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/** Opt-in PostgreSQL test. Set PRODUCTO_OUTBOX_TEST_DB to a new, empty
 * lab_producto_outbox_tests_* database on localhost:55432, with DB_USERNAME and DB_PASSWORD.
 * Run only this class with -Dtest=ProductoOutboxPostgresMigrationTests
 * -Dsurefire.excludedGroups= -Dgroups=postgres. Leaves the database intact.
 */
@Tag("postgres")
class ProductoOutboxPostgresMigrationTests {

    @Test
    void migrationsBackfillLegacyRowsAndRequireAggregateId() {
        String name = System.getenv("PRODUCTO_OUTBOX_TEST_DB");
        if (name == null || !name.matches("lab_producto_outbox_tests_[a-z0-9_]+")) {
            throw new IllegalStateException("PRODUCTO_OUTBOX_TEST_DB must name a new lab_producto_outbox_tests_* database");
        }
        int port = ProductoOutboxPostgresIntegrationTests.localPort("PRODUCTO_OUTBOX_TEST_PG_PORT", 55432);
        var dataSource = new DriverManagerDataSource("jdbc:postgresql://localhost:" + port + "/" + name,
                System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables where table_schema='public'",
                Integer.class)).as("Test database must be empty").isZero();

        new ResourceDatabasePopulator(new ClassPathResource("db/productos/V1__producto_outbox.sql")).execute(dataSource);
        String insert = """
                insert into producto_outbox_events
                    (event_id, event_type, payload, destination, attempts, available_at, status, created_at)
                values (?, 'producto.creado', ?, 'sqs', 0, current_timestamp, 'PENDING', current_timestamp)
                """;
        UUID eventId = UUID.randomUUID();
        String payload = "{\"productoId\":987654321}";
        jdbc.update(insert, eventId, payload);

        new ResourceDatabasePopulator(new ClassPathResource("db/productos/V2__outbox_aggregate_order.sql"))
                .execute(dataSource);

        assertThat(jdbc.queryForObject("select aggregate_id from producto_outbox_events where event_id=?",
                Long.class, eventId)).isEqualTo(987654321L);
        assertThat(jdbc.queryForObject("select payload from producto_outbox_events where event_id=?",
                String.class, eventId)).isEqualTo(payload);
        assertThat(jdbc.queryForObject("select indexdef from pg_indexes where schemaname='public' and indexname=?",
                String.class, "idx_producto_outbox_predecessor"))
                .contains("(aggregate_id, destination, id)", "WHERE", "SENT");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), payload))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("aggregate_id");
    }
}
