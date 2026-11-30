# Arquitectura de Dos Nodos

## Topología

Este laboratorio académico implementa un clúster de dos nodos RabbitMQ con las siguientes características:

### Componentes

1. **Nodos**: rabbit-node1 y rabbit-node2
2. **Red Docker**: academic_net (bridge)
3. **Volúmenes**: rabbit1-data y rabbit2-data (exclusivos)
4. **Puertos**:
   - AMQP: 5672 (rabbit-node1), 5673 (rabbit-node2)
   - Management: 15672 (rabbit-node1), 15673 (rabbit-node2)
   - Publicados en loopback: 127.0.0.1:18687-18688 y 127.0.0.1:15687-15688

### Configuración Clave

- **Erlang Cookie**: ${ACADEMIC_RABBITMQ_ERLANG_COOKIE} (compartido)
- **Vhost**: /academico (exclusivo para laboratorio)
- **Usuario**: admin / admin
- **Cluster**: rabbit-cluster-academic
- **Healthchecks**: rabbit-diagnostics ping

## Formación del Clúster

Los nodos se unen mediante `rabbitmqctl join_cluster`. El clúster proporciona tolerancia limitada a fallos de nodo único, pero no es tolerante a particiones de red o fallos simultáneos de nodos.

## Documentación

Los componentes están documentados en `docs/rabbitmq/03-exchanges-colas-dlq.md`.

## Diagrama Mermaid

```mermaid
graph LR
    subgraph Nodes[RabbitMQ Nodes]
        N1[rabbit-node1]
        N2[rabbit-node2]
    end
    subgraph Cluster[Cluster: rabbit-cluster-academic]
        N1 --> N2
    end
    subgraph Exchanges[Exchanges]
        DE[direct_academic]
        TE[topic_academic]
    end
    subgraph Queues[Queues]
        Q1[queue.direct.orders]
        Q2[queue.topic.notifications]
        Q3[queue.fallback.events]
        DLQ1[dlq.direct.orders]
        DLQ2[dlq.topic.notifications]
        DLQ3[dlq.fallback.events]
    end
    subgraph Bindings[Bindings]
        DE --> Q1
        TE --> Q2
        DE --> DLQ1
        TE --> DLQ2
    end
end
```