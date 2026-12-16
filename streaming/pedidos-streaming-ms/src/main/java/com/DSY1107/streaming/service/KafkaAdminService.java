package com.DSY1107.streaming.service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ListOffsetsResult.ListOffsetsResultInfo;
import org.apache.kafka.clients.admin.ListTopicsOptions;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.ConsumerGroupState;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.BrokerNotAvailableException;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.DSY1107.streaming.dto.BrokerInfo;
import com.DSY1107.streaming.dto.ConsumerGroupDetalle;
import com.DSY1107.streaming.dto.ConsumerGroupResumen;
import com.DSY1107.streaming.dto.CrearTopicoRequest;
import com.DSY1107.streaming.dto.MiembroInfo;
import com.DSY1107.streaming.dto.ModificarTopicoRequest;
import com.DSY1107.streaming.dto.OffsetGrupo;
import com.DSY1107.streaming.dto.ParticionInfo;
import com.DSY1107.streaming.dto.TopicoDetalle;
import com.DSY1107.streaming.dto.TopicoResumen;

/**
 * Unico punto que habla con AdminClient. Los errores de Kafka (TopicExists, UnknownTopic, GroupNotEmpty...)
 * se propagan tal cual y ApiExceptionHandler los traduce a HTTP.
 */
@Service
public class KafkaAdminService {

	private static final Logger log = LoggerFactory.getLogger(KafkaAdminService.class);

	private final AdminClient admin;
	private final long timeoutSegundos;

	public KafkaAdminService(AdminClient admin, @Value("${pedidos.kafka.admin.timeout-segundos:10}") long timeoutSegundos) {
		this.admin = admin;
		this.timeoutSegundos = timeoutSegundos;
	}

	// ---------- Topicos ----------

	public TopicoDetalle crearTopico(CrearTopicoRequest req) {
		NewTopic topico = new NewTopic(req.nombre(), req.particiones(), req.replicas());
		if (req.configuraciones() != null) {
			topico.configs(req.configuraciones());
		}
		esperar(admin.createTopics(List.of(topico)).all());
		log.info("[KAFKA-ADMIN] Topico creado: {} (particiones={}, replicas={}, configs={})",
				req.nombre(), req.particiones(), req.replicas(), req.configuraciones());
		return detalleRecienCreado(req.nombre());
	}

	/** Con varios brokers la metadata del topico nuevo tarda en propagarse: reintenta hasta 5 s antes de responder 404. */
	private TopicoDetalle detalleRecienCreado(String nombre) {
		for (int intento = 1; ; intento++) {
			try {
				return detalleTopico(nombre);
			} catch (UnknownTopicOrPartitionException e) {
				if (intento == 10) {
					throw e;
				}
				try {
					Thread.sleep(500);
				} catch (InterruptedException ie) {
					Thread.currentThread().interrupt();
					throw e;
				}
			}
		}
	}

	public List<TopicoResumen> listarTopicos(boolean incluirInternos) {
		var nombres = esperar(admin.listTopics(new ListTopicsOptions().listInternal(incluirInternos)).names());
		List<TopicoResumen> topicos = esperar(admin.describeTopics(nombres).allTopicNames()).values().stream()
				.map(d -> new TopicoResumen(d.name(), d.partitions().size(), d.isInternal()))
				.sorted(Comparator.comparing(TopicoResumen::nombre))
				.toList();
		log.info("[KAFKA-ADMIN] Topicos listados: {} (incluirInternos={})", topicos.size(), incluirInternos);
		return topicos;
	}

	public TopicoDetalle detalleTopico(String nombre) {
		TopicDescription desc = esperar(admin.describeTopics(List.of(nombre)).allTopicNames()).get(nombre);

		ConfigResource recurso = new ConfigResource(ConfigResource.Type.TOPIC, nombre);
		Config config = esperar(admin.describeConfigs(List.of(recurso)).all()).get(recurso);
		Map<String, String> configuracion = config.entries().stream()
				.filter(e -> !e.isDefault())
				.collect(Collectors.toMap(ConfigEntry::name, e -> String.valueOf(e.value()), (a, b) -> a, TreeMap::new));

		List<TopicPartition> particiones = desc.partitions().stream()
				.map(p -> new TopicPartition(nombre, p.partition()))
				.toList();
		var inicio = offsets(particiones, OffsetSpec.earliest());
		var fin = offsets(particiones, OffsetSpec.latest());

		List<ParticionInfo> info = desc.partitions().stream()
				.map(p -> {
					TopicPartition tp = new TopicPartition(nombre, p.partition());
					return new ParticionInfo(p.partition(),
							p.leader() == null ? null : p.leader().id(),
							p.replicas().stream().map(Node::id).toList(),
							p.isr().stream().map(Node::id).toList(),
							inicio.get(tp).offset(), fin.get(tp).offset());
				})
				.toList();
		log.info("[KAFKA-ADMIN] Detalle de topico: {} ({} particiones)", nombre, info.size());
		return new TopicoDetalle(nombre, desc.isInternal(), info, configuracion);
	}

	/** Aumenta particiones y/o cambia configs. Valor null en el mapa = DELETE (vuelve al default); el resto es SET. */
	public TopicoDetalle modificarTopico(String nombre, ModificarTopicoRequest req) {
		TopicoDetalle actual = detalleTopico(nombre);
		if (req.particiones() != null && req.particiones() != actual.particiones().size()) {
			esperar(admin.createPartitions(Map.of(nombre, NewPartitions.increaseTo(req.particiones()))).all());
			log.info("[KAFKA-ADMIN] Topico {}: particiones {} -> {}", nombre, actual.particiones().size(), req.particiones());
		}
		if (req.configuraciones() != null && !req.configuraciones().isEmpty()) {
			alterarConfigs(new ConfigResource(ConfigResource.Type.TOPIC, nombre), req.configuraciones());
			log.info("[KAFKA-ADMIN] Topico modificado: {} (configs={})", nombre, req.configuraciones());
		}
		return detalleTopico(nombre);
	}

	public void eliminarTopico(String nombre) {
		esperar(admin.deleteTopics(List.of(nombre)).all());
		log.info("[KAFKA-ADMIN] Topico eliminado: {}", nombre);
	}

	// ---------- Brokers ----------

	public List<BrokerInfo> listarBrokers() {
		var cluster = admin.describeCluster();
		Node controlador = esperar(cluster.controller());
		return esperar(cluster.nodes()).stream()
				.map(n -> new BrokerInfo(n.id(), n.host(), n.port(), controlador != null && n.id() == controlador.id()))
				.sorted(Comparator.comparingInt(BrokerInfo::id))
				.toList();
	}

	/** Configuracion efectiva del broker (todas las claves, con su valor actual). */
	public Map<String, String> configBroker(int brokerId) {
		ConfigResource recurso = brokerRecurso(brokerId);
		Config config = esperar(admin.describeConfigs(List.of(recurso)).all()).get(recurso);
		return config.entries().stream()
				.collect(Collectors.toMap(ConfigEntry::name, e -> String.valueOf(e.value()), (a, b) -> a, TreeMap::new));
	}

	/** Solo las configs dinamicas (p. ej. log.retention.ms, message.max.bytes); las estaticas Kafka las rechaza con 400. */
	public Map<String, String> modificarConfigBroker(int brokerId, Map<String, String> configuraciones) {
		alterarConfigs(brokerRecurso(brokerId), configuraciones);
		log.info("[KAFKA-ADMIN] Broker {} modificado (configs={})", brokerId, configuraciones);
		return configBroker(brokerId);
	}

	private ConfigResource brokerRecurso(int brokerId) {
		boolean existe = listarBrokers().stream().anyMatch(b -> b.id() == brokerId);
		if (!existe) {
			throw new BrokerNotAvailableException("El broker " + brokerId + " no existe en el cluster");
		}
		return new ConfigResource(ConfigResource.Type.BROKER, String.valueOf(brokerId));
	}

	private void alterarConfigs(ConfigResource recurso, Map<String, String> configuraciones) {
		List<AlterConfigOp> ops = configuraciones.entrySet().stream()
				.map(e -> e.getValue() == null
						? new AlterConfigOp(new ConfigEntry(e.getKey(), ""), AlterConfigOp.OpType.DELETE)
						: new AlterConfigOp(new ConfigEntry(e.getKey(), e.getValue()), AlterConfigOp.OpType.SET))
				.toList();
		esperar(admin.incrementalAlterConfigs(Map.of(recurso, ops)).all());
	}

	// ---------- Consumer groups ----------

	public List<ConsumerGroupResumen> listarGrupos() {
		List<ConsumerGroupResumen> grupos = esperar(admin.listConsumerGroups().all()).stream()
				.map(g -> new ConsumerGroupResumen(g.groupId(), g.state().map(Enum::name).orElse("UNKNOWN")))
				.sorted(Comparator.comparing(ConsumerGroupResumen::groupId))
				.toList();
		log.info("[KAFKA-ADMIN] Consumer groups listados: {}", grupos.size());
		return grupos;
	}

	public ConsumerGroupDetalle detalleGrupo(String groupId) {
		ConsumerGroupDescription desc = esperar(admin.describeConsumerGroups(List.of(groupId)).describedGroups().get(groupId));
		// Kafka no falla con un grupo inexistente: lo describe como DEAD sin miembros
		if (desc.state() == ConsumerGroupState.DEAD) {
			throw new GroupIdNotFoundException("El consumer group '" + groupId + "' no existe");
		}

		List<MiembroInfo> miembros = desc.members().stream()
				.map(m -> new MiembroInfo(m.consumerId(), m.clientId(), m.host(),
						m.assignment().topicPartitions().stream().map(TopicPartition::toString).sorted().toList()))
				.toList();

		Map<TopicPartition, OffsetAndMetadata> consumidos = new HashMap<>(
				esperar(admin.listConsumerGroupOffsets(groupId).partitionsToOffsetAndMetadata()));
		consumidos.values().removeIf(o -> o == null);
		var fin = offsets(consumidos.keySet(), OffsetSpec.latest());

		List<OffsetGrupo> offsets = consumidos.entrySet().stream()
				.map(e -> {
					long finParticion = fin.get(e.getKey()).offset();
					long consumido = e.getValue().offset();
					return new OffsetGrupo(e.getKey().topic(), e.getKey().partition(), consumido, finParticion,
							Math.max(0, finParticion - consumido));
				})
				.sorted(Comparator.comparing(OffsetGrupo::topico).thenComparingInt(OffsetGrupo::particion))
				.toList();
		long lagTotal = offsets.stream().mapToLong(OffsetGrupo::lag).sum();

		log.info("[KAFKA-ADMIN] Detalle de consumer group: {} (estado={}, miembros={}, lagTotal={})",
				groupId, desc.state(), miembros.size(), lagTotal);
		return new ConsumerGroupDetalle(groupId, desc.state().name(),
				desc.coordinator() == null ? null : desc.coordinator().id(), miembros, offsets, lagTotal);
	}

	/** Un grupo con consumidores activos lo rechaza el broker con GroupNotEmptyException (409). */
	public void eliminarGrupo(String groupId) {
		esperar(admin.deleteConsumerGroups(List.of(groupId)).all());
		log.info("[KAFKA-ADMIN] Consumer group eliminado: {}", groupId);
	}

	// ---------- Apoyo ----------

	private Map<TopicPartition, ListOffsetsResultInfo> offsets(java.util.Collection<TopicPartition> particiones, OffsetSpec spec) {
		if (particiones.isEmpty()) {
			return Map.of();
		}
		return esperar(admin.listOffsets(particiones.stream().collect(Collectors.toMap(Function.identity(), tp -> spec))).all());
	}

	/** Espera con timeout y desenvuelve la causa real para que el handler la mapee a HTTP. */
	private <T> T esperar(KafkaFuture<T> futuro) {
		try {
			return futuro.get(timeoutSegundos, TimeUnit.SECONDS);
		} catch (ExecutionException e) {
			if (e.getCause() instanceof KafkaException ke) {
				throw ke;
			}
			throw new KafkaException(e.getCause());
		} catch (java.util.concurrent.TimeoutException e) {
			log.warn("[KAFKA-ADMIN] Timeout de {}s esperando al broker", timeoutSegundos);
			throw new TimeoutException("Kafka no respondio en " + timeoutSegundos + "s");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new KafkaException("Operacion interrumpida", e);
		}
	}
}
