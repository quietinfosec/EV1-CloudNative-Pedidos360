# Limitaciones de Alta Disponibilidad (HA) - Laboratorio Académico

## Configuración Actual

El laboratorio utiliza un clúster de **dos nodos** RabbitMQ. Esta sección documenta las limitaciones reales de esta arquitectura.

### ¿Qué se Verifica?

- **Membresía de clúster**: Ambos nodos aparecen en `rabbitmqctl cluster_status`
- **AMQP operativo**: Ambos nodos escuchan en puertos diferentes
- **Management API**: Disponible en ambos nodos
- **Particiones**: Ausentes (healthy clúster)

### Limitaciones Reales

#### 1. Tolerancia a Fallos de Nodo

| Scenario | Resultado |
|----------|-----------|
| Caída de rabbit-node1 | rabbit-node2 continúa operando pero **no hay replicación** de colas |
| Caída de rabbit-node2 | rabbit-node1 continúa operando pero **no hay replicación** de colas |
| Caída simultánea | Pérdida total del servicio |

> **Nota crítico**: Un clúster de 2 nodos **no** proporciona alta disponibilidad automática para las colas. Si un nodo falla, las colas clásicas en ese nodo quedan inaccesibles hasta que el nodo se reanude.

#### 2. Tipo de Cola y Replicación

| Tipo de Cola | Replicación en RF=2 | Comentario |
|--------------|---------------------|------------|
| Classic | ❌ No automática | Requieren políticas manuales |
| Quorum | ⚠️ Mayoría requerida | 2 nodos → mayoría requiere ≥2; caída de 1 deja 1 nodo (disponible pero limitada) |

> **Recomendación**: Si se requiere HA verdadera, se debe usar RF=3 o más. En este laboratorio académico RF=2 se mantiene por simplicidad didáctica.

#### 3. Interrupción de Servicios

| Tipo | Impacto |
|------|---------|
| Reinicio de nodo individual | Pérdida temporal de AMQP en ese nodo |
| Reinicio completo del clúster | Tiempo de recuperación ≈ 30-60 segundos |
| Partición de red | División de cerebros posible (split-brain) |

## Documentación de Resultados

### Estado del Clúster

```bash
docker exec rabbit-node1 rabbitmqctl cluster_status
Cluster name: rabbit@rabbit-cluster-academic
Disk Nodes: rabbit@rabbit-node1, rabbit@rabbit-node2
Running Nodes: rabbit@rabbit-node1, rabbit@rabbit-node2
```

> **Importante**: Aunque el clúster está formado, las colas classic no se replican automáticamente entre nodos. Esto es una limitación arquitectónica, no un error de configuración.

### Configuración Documentada

Se recomienda documentar explícitamente que este laboratorio:
- Utiliza 2 nodos por simplicidad académica
- No garantiza disponibilidad ante caída de nodo sin configuración adicional
- Es un laboratorio de pruebas, no producción
- Las colas Quorum requieren mayoría y con 2 nodos proporcionan disponibilidad limitada

## Recomendaciones para HA Real

1. **Usar Quorum queues** con RF≥3
2. **Configurar políticas de replicación** si es necesario
3. **Implementar patrones de consumo** con conmutación por falla
4. **Monitorear** con Management API y alertas

## Diagrama de Limitaciones

```mermaid
graph LR
    subgraph Node1[rabbit-node1]
        Q1[queue.direct.orders]
    end
    subgraph Node2[rabbit-node2]
        Q2[queue.topic.notifications]
    end
    style Node1 fill:#f9f,stroke:#333,stroke-width:2px
    style Node2 fill:#f9f,stroke:#333,stroke-width:2px
    note HaLim [Limitaciones HA]
    HaLim:: This cluster RF=2 does NOT auto-replicate classic queues
    HaLim:: Node failure = queue unavailability until restart
    HaLim:: Quorum queues require majority (RF=3+ recommended)
    end
```