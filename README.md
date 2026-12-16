# Pedidos360 · DSY1107 Desarrollo Cloud Native I

Sistema de pedidos distribuido con tres partes:

- **IDaaS y API Manager en AWS:** Cognito, API Gateway con JWT, backend Spring Boot en ECS, RDS PostgreSQL y frontend en Amplify.
- **Mensajería asíncrona:** clúster RabbitMQ de 3 nodos con colas quorum y DLQ.
- **Streaming:** Kafka con 3 Zookeeper, 3 brokers y Kafka-UI.

| Parte | Carpeta | Dónde corre | Guía |
|---|---|---|---|
| Backend, frontend, Cognito, API Gateway, RDS | `backend/`, `frontend/`, `terraform/`, `user-token-ms/` | AWS | esta página |
| RabbitMQ (clúster de 3 nodos) | `messaging/` | Docker local | [`messaging/README.md`](messaging/README.md) |
| Kafka (3 ZK + 3 brokers + Kafka-UI) | `streaming/` | Docker local | [`streaming/README.md`](streaming/README.md) |
| Informe y presentación EP4 | `docs/entrega/` | — | evidencias en `docs/evidencias/ep4-2026-12-16/` |

---

## Arranque rápido (día de la defensa)

**Requisitos:**

- Docker Desktop encendido, Node 22, Java 21 (para Kafka con `mvnw`) y Git Bash.
- Para AWS, las credenciales vigentes del Learner Lab en `~/.aws/credentials`.

Terraform y la AWS CLI no hacen falta en el equipo, porque corren dentro de `scripts/toolbox.sh`.

### 1. AWS: comprobar que sigue arriba

```bash
curl -s -o /dev/null -w "%{http_code}\n" https://main.d1yyol1q09itfn.amplifyapp.com/                      # 200
curl -s -o /dev/null -w "%{http_code}\n" https://i1jiajhhc6.execute-api.us-east-1.amazonaws.com/pedidos   # 401 (sin token)
```

Si falla porque el lab se reinició, cambió la cuenta o vencieron las credenciales, ve a [Redesplegar AWS](#redesplegar-aws).

### 2. RabbitMQ (~2 min)

```bash
cd messaging && docker compose --profile apps up -d --build --wait && bash scripts/prueba-e2e.sh
```

Panel: http://localhost:15672 (`admin` / `admin123`).

### 3. Kafka (~1 min, más el arranque del microservicio)

```bash
cd streaming && docker compose up -d
cd pedidos-streaming-ms && ./mvnw spring-boot:run        # dejar corriendo en otra terminal
bash streaming/scripts/prueba-casos-kafka.sh             # desde la raíz, con el microservicio arriba
```

Kafka-UI: http://localhost:8085.

### 4. Login con cada rol

Abre el frontend y pulsa **Iniciar sesión con Hosted UI**. Todas las cuentas usan la contraseña `Pedidos360!`. Para cambiar de rol, cierra la sesión y vuelve a entrar en la misma pestaña.

| Usuario | Grupo | Scopes | Puede |
|---|---|---|---|
| `lector@pedidos360.com` | lectores | `pedidos/read` | solo leer (POST, PUT y DELETE dan 403) |
| `cliente@pedidos360.com` | clientes | `read`, `write` | leer, crear, modificar y borrar |
| `editor@pedidos360.com` | editores | `read`, `approve` | leer, modificar y borrar (POST da 403) |
| `admin@pedidos360.com` | administradores | `read`, `write`, `approve` | todo |

---

## Direcciones y puertos

| Qué | Dirección |
|---|---|
| Frontend (Amplify) | https://main.d1yyol1q09itfn.amplifyapp.com |
| API Gateway | https://i1jiajhhc6.execute-api.us-east-1.amazonaws.com |
| Cognito | user pool `us-east-1_Yc4AtFE2b`; Hosted UI en `dsy1107-matias-araos.auth.us-east-1.amazoncognito.com` |
| RabbitMQ Management | http://localhost:15672, :15673 y :15674 |
| pedidos-mensajeria-ms / rabbit-admin-ms | http://localhost:8091 / http://localhost:8097 |
| Kafka brokers | localhost:9092, 9093 y 9094 |
| Kafka-UI | http://localhost:8085 |
| pedidos-streaming-ms | http://localhost:8092 |

Las direcciones de AWS cambian si se vuelve a crear la infraestructura. Las nuevas aparecen al final de `desplegar-aws.sh`. También se pueden ver con `./scripts/toolbox.sh terraform -chdir=terraform output`.

## Rutas de API Gateway

| Ruta | Autorización | Scopes aceptados |
|---|---|---|
| `GET /publico/datos` | ninguna | — |
| `GET /datos` | JWT | `openid` |
| `GET /pedidos`, `GET /pedidos/{id}` | JWT | `pedidos/read` o `solicitudes/read` |
| `POST /pedidos` | JWT | `pedidos/write` o `solicitudes/write` |
| `PUT /pedidos/{id}`, `DELETE /pedidos/{id}` | JWT | `write` o `approve` |

Respuestas esperadas:

- **401:** sin token o con la firma alterada.
- **403:** token válido, pero sin el scope de la ruta.
- **400:** pedido inválido, sin datos o con monto menor o igual a 0.

El backend vuelve a validar el JWT en `SecurityConfig`, como defensa en profundidad.

---

## Redesplegar AWS

Un solo script hace todo:

- `terraform apply`;
- la imagen del backend a ECR y ECS, y el reapunte de API Gateway;
- el build y la publicación del frontend en Amplify, con su `config.json`.

```bash
./scripts/desplegar-aws.sh            # todo (~15 min; RDS es lo que más tarda). Terraform pide escribir "yes"
./scripts/desplegar-aws.sh backend    # solo republicar el backend después de cambiar código
./scripts/desplegar-aws.sh frontend   # solo republicar el frontend
./scripts/desplegar-aws.sh destroy    # borrar todo al terminar el semestre
```

**Si la cuenta de AWS Academy cambió:** el `terraform/terraform.tfstate` local apunta a recursos de la cuenta anterior. Muévelo antes de desplegar:

```bash
mkdir -p .estado-anterior/$(date +%F) && mv terraform/terraform.tfstate* .estado-anterior/$(date +%F)/
```

## Pruebas automáticas

```bash
cd backend && ./mvnw test                                    # 11 tests
cd messaging/pedidos-mensajeria-ms && ./mvnw test            # 9 tests
cd messaging/rabbit-admin-ms && ./mvnw test                  # 10 tests
cd streaming/pedidos-streaming-ms && ./mvnw test             # 19 tests
cd frontend && npm ci && npm run build && npm test           # build + 5 tests
cd user-token-ms && node --test                              # Lambda pre-token
```

GitHub Actions (`.github/workflows/`) compila el backend, el frontend y la mensajería en cada push.

## Problemas comunes

| Síntoma | Solución |
|---|---|
| `aws` o `terraform` fallan con un error TLS o de certificado | Ejecútalos con `./scripts/toolbox.sh ...`. El contenedor no pasa por el proxy TLS del equipo |
| `ExpiredToken` o `InvalidClientTokenId` | Copia otra vez las credenciales del Learner Lab en `~/.aws/credentials` |
| El frontend dice "No hay sesión activa" después de iniciar sesión | Iniciaste sesión en otra pestaña o en otro navegador. La sesión vive en el `sessionStorage` de esa pestaña |
| `redirect_mismatch` en Cognito | La URL de Amplify cambió. Corre `./scripts/desplegar-aws.sh` para regenerar el cliente y el `config.json` |
| `prueba-casos-kafka.sh` falla desde el primer caso | El microservicio no está arriba. Revisa `curl localhost:8092/actuator/health` |
| Puerto ocupado (8092, 15672, 9092) | Usa `docker ps` y detén el contenedor o el proceso que lo ocupa |

## Estructura

```
backend/            Spring Boot 3 (Java 21): CRUD de pedidos, JWT, JPA y eventos a RabbitMQ
frontend/           React + Vite: login PKCE, CRUD y consola de pruebas por rol
user-token-ms/      Lambda pre-token de Cognito: agrega scopes según el grupo
terraform/          Cognito, Lambda, API Gateway, ECR, ECS, RDS y Amplify
messaging/          docker-compose RabbitMQ (3 nodos) + pedidos-mensajeria-ms + rabbit-admin-ms
streaming/          docker-compose Kafka (3 ZK + 3 brokers + Kafka-UI) + pedidos-streaming-ms
terraform-rabbitmq/, terraform-kafka/   despliegue opcional de los clústeres en EC2
scripts/            toolbox.sh, desplegar-aws.sh, publicar-ecs.sh, publicar-amplify.sh, config-frontend.sh
docs/               diseño de RabbitMQ, informe y presentación EP4, evidencias
```
