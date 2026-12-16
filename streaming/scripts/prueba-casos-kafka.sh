#!/usr/bin/env bash
# Bateria de casos reales contra el cluster Kafka (3 ZK + 3 brokers) y pedidos-streaming-ms.
# Requiere: docker compose up -d (en streaming/) y el microservicio en :8092.
#   bash streaming/scripts/prueba-casos-kafka.sh
set -uo pipefail
B=${B:-http://localhost:8092}
K=$B/api/kafka/admin
CUERPO=$(mktemp)
fallos=0

t() { # $1=codigo esperado $2=descripcion, resto = args de curl
  local exp=$1 desc=$2; shift 2
  local code; code=$(curl -s -o "$CUERPO" -w '%{http_code}' -H 'Content-Type: application/json' "$@")
  if [ "$code" = "$exp" ]; then printf "  [OK]   %-56s %s\n" "$desc" "$code"
  else printf "  [FAIL] %-56s esperado %s, obtuvo %s\n" "$desc" "$exp" "$code"; fallos=$((fallos + 1)); fi
}
campo() { python -c "import json,sys;d=json.load(open(sys.argv[1]));print($1)" "$CUERPO"; }
esperar_brokers() { # hasta que los 3 brokers esten de vuelta
  for _ in $(seq 1 30); do
    [ "$(curl -s $K/brokers | python -c 'import json,sys;print(len(json.load(sys.stdin)))' 2>/dev/null)" = 3 ] && return
    sleep 2
  done
}
describe() { docker exec pedidos360-kafka-1 kafka-topics --bootstrap-server kafka-1:29092 --describe --topic "$1" | head -1 | tr '\t' ' '; }

echo "1. Administracion de topicos"
t 200 "GET brokers" $K/brokers
t 200 "GET topics" $K/topics
t 201 "POST crear casos-ep4 (3 part, 3 rep, retention 60s)" -X POST $K/topics -d '{"nombre":"casos-ep4","particiones":3,"replicas":3,"configuraciones":{"retention.ms":"60000"}}'
t 409 "POST crear duplicado" -X POST $K/topics -d '{"nombre":"casos-ep4","particiones":3,"replicas":3}'
t 400 "POST replicas 4 con 3 brokers" -X POST $K/topics -d '{"nombre":"casos-x","particiones":1,"replicas":4}'
t 400 "POST nombre interno __x" -X POST $K/topics -d '{"nombre":"__x","particiones":1,"replicas":1}'
t 400 "POST particiones 0" -X POST $K/topics -d '{"nombre":"casos-y","particiones":0,"replicas":1}'
t 400 "POST configuracion inexistente" -X POST $K/topics -d '{"nombre":"casos-z","particiones":1,"replicas":3,"configuraciones":{"no.existe":"1"}}'
t 200 "GET detalle casos-ep4" $K/topics/casos-ep4
t 200 "PUT cleanup.policy=compact" -X PUT $K/topics/casos-ep4 -d '{"configuraciones":{"cleanup.policy":"compact"}}'
t 200 "PUT retention.ms=null (vuelve al default)" -X PUT $K/topics/casos-ep4 -d '{"configuraciones":{"retention.ms":null}}'
t 200 "PUT aumentar particiones a 5" -X PUT $K/topics/casos-ep4 -d '{"particiones":5}'
t 400 "PUT reducir particiones a 2" -X PUT $K/topics/casos-ep4 -d '{"particiones":2}'
t 400 "PUT sin cambios" -X PUT $K/topics/casos-ep4 -d '{"configuraciones":{}}'
t 404 "PUT topico inexistente" -X PUT $K/topics/no-existe -d '{"configuraciones":{"retention.ms":"1"}}'
echo "     $(describe casos-ep4)"

echo "2. Configuracion de brokers"
t 200 "GET config broker 2" $K/brokers/2/config
t 200 "PUT broker 2 log.retention.ms=86400000" -X PUT $K/brokers/2/config -d '{"configuraciones":{"log.retention.ms":"86400000"}}'
echo "     $(docker exec pedidos360-kafka-1 kafka-configs --bootstrap-server kafka-1:29092 --entity-type brokers --entity-name 2 --describe | sed -n 2p | cut -c1-40)"
t 200 "PUT broker 2 log.retention.ms=null (default)" -X PUT $K/brokers/2/config -d '{"configuraciones":{"log.retention.ms":null}}'
t 400 "PUT configuracion estatica (broker.id)" -X PUT $K/brokers/2/config -d '{"configuraciones":{"broker.id":"9"}}'
t 404 "GET broker 9 inexistente" $K/brokers/9/config

echo "3. Productores y consumidores"
t 202 "POST /api/streaming/demo (4 sin key + 5 con key)" -X POST $B/api/streaming/demo
sleep 3
curl -s $B/api/streaming/recibidos | python -c "
import json,sys; m=json.load(sys.stdin); ks={}
[ks.setdefault(x['key'],set()).add(x['particion']) for x in m if x['key']]
print('     recibidos:',len(m),'| particiones por key:',{k:sorted(v) for k,v in sorted(ks.items())})"
t 202 "POST /api/pipeline/demo (normal, sospechoso, ignorado)" -X POST $B/api/pipeline/demo
sleep 4
curl -s $B/api/pipeline/alertas | python -c "import json,sys;a=json.load(sys.stdin);print('     alertas para:',sorted({x['alerta']['cliente'] for x in a}))"

echo "4. Consumer groups"
t 200 "GET consumer-groups" $K/consumer-groups
t 200 "GET detalle pedidos-streaming-group" $K/consumer-groups/pedidos-streaming-group
echo "     estado=$(campo "d['estado']") miembros=$(campo "len(d['miembros'])") lagTotal=$(campo "d['lagTotal']")"
t 409 "DELETE grupo con consumidores activos" -X DELETE $K/consumer-groups/pedidos-streaming-group
t 404 "GET grupo inexistente" $K/consumer-groups/fantasma

echo "5. Tolerancia a fallos"
docker stop pedidos360-kafka-3 >/dev/null; sleep 10
t 200 "kafka-3 caido: GET brokers" $K/brokers
echo "     brokers vivos: $(campo "[b['id'] for b in d]")"
t 202 "kafka-3 caido: el productor sigue publicando" -X POST $B/api/streaming/demo
echo "     $(docker exec pedidos360-kafka-1 kafka-topics --bootstrap-server kafka-1:29092 --describe --topic pedidos-particiones | sed -n 2p | tr '\t' ' ')"
docker start pedidos360-kafka-3 >/dev/null; esperar_brokers
docker stop pedidos360-zookeeper-3 >/dev/null; sleep 5
t 201 "zookeeper-3 caido: crear topico casos-zk (3x3)" -X POST $K/topics -d '{"nombre":"casos-zk","particiones":3,"replicas":3}'
docker start pedidos360-zookeeper-3 >/dev/null

echo "6. Eliminacion"
t 204 "DELETE casos-ep4" -X DELETE $K/topics/casos-ep4
t 204 "DELETE casos-zk" -X DELETE $K/topics/casos-zk
t 404 "DELETE casos-ep4 otra vez" -X DELETE $K/topics/casos-ep4

rm -f "$CUERPO"
echo
[ "$fallos" -eq 0 ] && echo "RESULTADO: todo OK" || { echo "RESULTADO: $fallos fallos"; exit 1; }
