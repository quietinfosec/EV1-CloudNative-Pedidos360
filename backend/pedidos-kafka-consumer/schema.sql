-- Execute manually against the dedicated consumer database, never against pedidos-service.
CREATE TABLE consumer_event_audit (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    pedido_id BIGINT NOT NULL,
    estado VARCHAR(100) NOT NULL,
    occurred_at TIMESTAMP NOT NULL,
    processed_at TIMESTAMP NOT NULL,
    correlation_id VARCHAR(200)
);
