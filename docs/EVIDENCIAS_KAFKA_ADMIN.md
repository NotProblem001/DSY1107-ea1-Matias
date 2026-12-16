# Evidencias: API de administración de Kafka (pedidos-streaming-ms)

Ejecución real del 2026-12-03 contra Kafka local (`streaming/docker-compose.yml`). El log completo de los 21 pasos, con cada comando y su respuesta, está en [`evidencias/kafka-admin-2026-12-03.txt`](evidencias/kafka-admin-2026-12-03.txt). Las imágenes miden 1600×900 (16:9) y se pueden insertar directo en las diapositivas.

## Orden sugerido para la presentación

| # | Imagen | Qué muestra |
|---|---|---|
| 1 | ![](evidencias/capturas/kafka-admin/01-arquitectura.png) | **Arquitectura:** el operador pasa por `FiltroOrigen`, luego `KafkaAdminController`, `KafkaAdminService`, `AdminClient` y llega al broker. Es una capa adicional, sin cambios en `KafkaTopicConfig`. |
| 2 | ![](evidencias/capturas/kafka-admin/06-terminal-crear-modificar.png) | **Crear y modificar:** POST devuelve 201 con particiones, ISR y offsets. PUT cambia `cleanup.policy` y devuelve `retention.ms` a su valor por defecto. |
| 3 | ![](evidencias/capturas/kafka-admin/11-kafka-ui-topicos.png) | **Kafka-UI:** `demo-admin` aparece con 3 particiones y 30 mensajes. |
| 4 | ![](evidencias/capturas/kafka-admin/12-kafka-ui-demo-admin.png) | **Kafka-UI:** `demo-admin` con política COMPACT. Los offsets por partición (12, 18 y 0) coinciden con los que entrega la API. |
| 5 | ![](evidencias/capturas/kafka-admin/13-kafka-ui-demo-admin-config.png) | **Kafka-UI:** `cleanup.policy=compact` (el valor por defecto es delete) y `retention.ms` de vuelta en 604800000, el valor por defecto. Confirma que el PUT se aplicó. |
| 6 | ![](evidencias/capturas/kafka-admin/08-terminal-consumer-group.png) | **Consumer group:** miembros, offsets y lag por partición. |
| 7 | ![](evidencias/capturas/kafka-admin/05-grafico-lag-particiones.png) | **Gráfico de lag:** se consumieron 9 de 30 mensajes, así que el lag total es 21. |
| 8 | ![](evidencias/capturas/kafka-admin/15-kafka-ui-grupo-evidencia.png) | **Kafka-UI** muestra el mismo lag total de 21, lo que valida el cálculo de la API. |
| 9 | ![](evidencias/capturas/kafka-admin/14-kafka-ui-consumers.png) | **Kafka-UI:** consumer groups del servicio y su estado (STABLE o EMPTY). |
| 10 | ![](evidencias/capturas/kafka-admin/02-mapeo-errores.png) | **Diagrama de manejo de errores:** cada excepción de Kafka y el código HTTP al que se traduce (400, 404, 409, 503 o 502). |
| 11 | ![](evidencias/capturas/kafka-admin/07-terminal-errores.png) | **Validaciones:** DTO inválido (400), tópico duplicado (409), réplicas mayores que la cantidad de brokers (400) y configuración inválida (400). |
| 12 | ![](evidencias/capturas/kafka-admin/09-terminal-eliminar-resiliencia.png) | **Eliminación y resiliencia:** un grupo activo no se puede borrar (409), el borrado da 204 y luego 404, y con el broker caído responde 503. |
| 13 | ![](evidencias/capturas/kafka-admin/03-matriz-pruebas.png) | **Matriz end-to-end:** 21 de 21 escenarios con el código HTTP esperado. |
| 14 | ![](evidencias/capturas/kafka-admin/04-grafico-codigos-http.png) | **Gráfico:** cuántas respuestas hubo de cada código HTTP en los 21 escenarios. |
| 15 | ![](evidencias/capturas/kafka-admin/10-tests-unitarios.png) | **Tests automatizados:** 16 de 16 OK. Incluye 9 tests nuevos de `KafkaAdminControllerTest`. |

## Cómo se reproduce

1. `docker compose up -d zookeeper kafka kafka-ui` en `streaming/`, y `./mvnw spring-boot:run` en `pedidos-streaming-ms`.
2. Ejecutar los `curl` de la sección "Administración de Kafka" de [`streaming/README.md`](../streaming/README.md).
3. Generar lag con un consumidor de prueba que lee solo 9 mensajes:
   `kafka-console-consumer --topic demo-admin --group grupo-evidencia --from-beginning --max-messages 9`
