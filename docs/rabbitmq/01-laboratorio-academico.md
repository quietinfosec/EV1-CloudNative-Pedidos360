# Laboratorio Académico de RabbitMQ

## Introducción

Este laboratorio académico está diseñado para demostrar los requisitos de EP5 y EP6 sin afectar la infraestructura productiva.

### Características

- **Dos nodos RabbitMQ** en clúster
- **Red Docker aislada** `academic_net`
- **Volúmenes exclusivos** para cada nodo
- **Puertos loopback** dedicados (18687-18688 para AMQP, 15687-15688 para Management)
- **Management UI** accesible en `http://localhost:15687` y `http://localhost:15688`
- **Configuración declarativa** con Docker Compose
- **Erlang cookie compartida** para comunicación segura
- **Usuario y contraseñas** configurables para el laboratorio

## Arquitectura

Este laboratorio está diseñado para pruebas académicas y no debe ser confundido con el clúster RabbitMQ original bloqueado por Khepri.

### Topología

- **Exchange**: `direct_academic`, `topic_academic`
- **Colas**: 3 colas principales, 3 DLQs correspondientes
- **Bindings**: configurados para routing específico
- **Vhost**: `/academico` exclusivo para este laboratorio

## Documentación de Pruebas

Los scripts de prueba están en `scripts/rabbitmq/` y pueden ejecutarse sin afectar otros entornos.

## Requisitos

- Docker Compose v3.8+
- Puertos 18687-18688 y 15687-15688 libres en localhost
- Acceso a internet para descarga de imágenes

## Seguridad

- Credenciales configuradas en `.env.rabbitmq-academic`
- Puertos publicados solo en loopback (127.0.0.1)
- Red Docker aislada (`academic_net`)
- Volúmenes nuevos (no reutilizados)