-- Apply to the dedicated consumer PostgreSQL database before enabling the Producto listener.
CREATE TABLE IF NOT EXISTS product_event_audit (
    consumer_name TEXT NOT NULL,
    event_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    event_version INTEGER NOT NULL,
    occurred_at TIMESTAMP NOT NULL,
    producto_id BIGINT NOT NULL,
    outcome TEXT NOT NULL CHECK (outcome = 'PROCESSED'),
    correlation_id VARCHAR(200),
    processed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    kafka_topic TEXT NOT NULL,
    kafka_partition INTEGER NOT NULL,
    kafka_offset BIGINT NOT NULL,
    kafka_key TEXT,
    PRIMARY KEY (consumer_name, event_id)
);
