-- Aplicar con productores y workers detenidos, después de V1, en una transacción.
-- Si un payload histórico no contiene un pedidoId válido, la migración falla sin borrar filas.
ALTER TABLE pedidos_outbox ADD COLUMN aggregate_id BIGINT;
UPDATE pedidos_outbox SET aggregate_id = (payload::jsonb ->> 'pedidoId')::bigint;
ALTER TABLE pedidos_outbox ALTER COLUMN aggregate_id SET NOT NULL;
CREATE INDEX idx_pedidos_outbox_ordering ON pedidos_outbox (aggregate_id, destination, id) WHERE status <> 'DELIVERED';
