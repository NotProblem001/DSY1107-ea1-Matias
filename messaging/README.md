# Pedidos360 — Mensajería con RabbitMQ (clúster de 3 nodos)

Detalle de diseño (colas, DLQ, confirmación manual, administrador): [`docs/EP3_RABBITMQ.md`](../docs/EP3_RABBITMQ.md).

## Levantar y probar

```bash
cd messaging
docker compose --profile apps up -d --build --wait   # 3 nodos + pedidos-mensajeria-ms + rabbit-admin-ms (~1-2 min)
docker exec rabbitmq-1 rabbitmqctl cluster_status    # debe listar los 3 nodos en "Running Nodes"
bash scripts/prueba-e2e.sh                           # 31 verificaciones, termina en "RESULTADO: todo OK"
N_CARGA=2000 PARALELO=20 bash scripts/prueba-resiliencia-carga.sh   # 24 verificaciones: TTL, reinicio de nodos y carga
```

Sin `--profile apps` solo se levanta el clúster. Para bajar todo: `docker compose --profile apps down` (agrega `-v` para borrar las colas).

| Servicio | URL | Notas |
|---|---|---|
| RabbitMQ Management | http://localhost:15672 (también :15673 y :15674) | `admin` / `admin123`, solo local |
| AMQP | localhost:5672, 5673, 5674 | un puerto por nodo |
| pedidos-mensajeria-ms | http://localhost:8091 | productor y consumidores |
| rabbit-admin-ms | http://localhost:8097/api/rabbitmq | administra colas, exchanges y bindings |

## Qué mostrar en la defensa

- **Overview → Nodes:** `rabbit@rabbitmq-1`, `-2` y `-3` en verde.
- **Queues:** `notificaciones.queue`, `tickets.queue` y `documentos.queue`, cada una con su `.dlq`. Todas son quorum y tienen `x-dead-letter-exchange=pedidos.dlx`.
- **Exchanges:** `pedidos.eventos` (topic), `pedidos.documentos` (direct) y `pedidos.dlx` (direct).
- **DLQ en logs:** `docker logs pedidos-mensajeria-ms | grep -i dlq`. Aparece el NACK después de 3 reintentos, el REJECT por error permanente y lo que registra `DlqConsumer`.
- **Failover:** `docker stop rabbitmq-2`, publica un pedido y comprueba que los consumidores siguen haciendo ACK. Después `docker start rabbitmq-2`.

## Problemas comunes

- **`prueba-e2e.sh` no muestra nada al pasarlo por un pipe:** redirige la salida a un archivo (`> salida.txt`) y revísalo.
- **Un nodo no se une al clúster:** `docker compose down -v` y vuelve a levantar. La cookie de Erlang tiene que ser la misma en los 3 nodos.
