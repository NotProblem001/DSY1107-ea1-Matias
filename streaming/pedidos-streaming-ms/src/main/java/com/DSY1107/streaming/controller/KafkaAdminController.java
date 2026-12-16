package com.DSY1107.streaming.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.DSY1107.streaming.dto.BrokerInfo;
import com.DSY1107.streaming.dto.ConsumerGroupDetalle;
import com.DSY1107.streaming.dto.ConsumerGroupResumen;
import com.DSY1107.streaming.dto.CrearTopicoRequest;
import com.DSY1107.streaming.dto.ModificarConfigRequest;
import com.DSY1107.streaming.dto.ModificarTopicoRequest;
import com.DSY1107.streaming.dto.Nombres;
import com.DSY1107.streaming.dto.TopicoDetalle;
import com.DSY1107.streaming.dto.TopicoResumen;
import com.DSY1107.streaming.service.KafkaAdminService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * API REST de administracion de Kafka (protegida por FiltroOrigen como el resto del servicio).
 *
 * <pre>
 * POST   /api/kafka/admin/topics                    crea topico (particiones, replicas, configs opcionales)
 * GET    /api/kafka/admin/topics?incluirInternos=   lista topicos (internos ocultos por defecto)
 * GET    /api/kafka/admin/topics/{nombre}           particiones, configuracion y offsets
 * PUT    /api/kafka/admin/topics/{nombre}           modifica configuracion (valor null = default) y/o aumenta particiones
 * DELETE /api/kafka/admin/topics/{nombre}           elimina el topico
 * GET    /api/kafka/admin/brokers                   brokers del cluster y cual es el controlador
 * GET    /api/kafka/admin/brokers/{id}/config       configuracion efectiva del broker
 * PUT    /api/kafka/admin/brokers/{id}/config       modifica configuracion dinamica del broker (null = default)
 * GET    /api/kafka/admin/consumer-groups           lista consumer groups
 * GET    /api/kafka/admin/consumer-groups/{id}      miembros, offsets y lag
 * DELETE /api/kafka/admin/consumer-groups/{id}      elimina (solo si no tiene consumidores activos)
 * </pre>
 */
@RestController
@RequestMapping("/api/kafka/admin")
public class KafkaAdminController {

	private final KafkaAdminService service;

	public KafkaAdminController(KafkaAdminService service) {
		this.service = service;
	}

	// ---------- Topicos ----------

	@PostMapping("/topics")
	public ResponseEntity<TopicoDetalle> crearTopico(@Valid @RequestBody CrearTopicoRequest req) {
		return ResponseEntity.status(HttpStatus.CREATED).body(service.crearTopico(req));
	}

	@GetMapping("/topics")
	public List<TopicoResumen> listarTopicos(@RequestParam(defaultValue = "false") boolean incluirInternos) {
		return service.listarTopicos(incluirInternos);
	}

	@GetMapping("/topics/{nombre}")
	public TopicoDetalle detalleTopico(@PathVariable @Pattern(regexp = Nombres.PATRON, message = Nombres.MENSAJE) String nombre) {
		return service.detalleTopico(nombre);
	}

	@PutMapping("/topics/{nombre}")
	public TopicoDetalle modificarTopico(
			@PathVariable @Pattern(regexp = Nombres.PATRON, message = Nombres.MENSAJE) String nombre,
			@Valid @RequestBody ModificarTopicoRequest req) {
		return service.modificarTopico(nombre, req);
	}

	@DeleteMapping("/topics/{nombre}")
	public ResponseEntity<Void> eliminarTopico(@PathVariable @Pattern(regexp = Nombres.PATRON, message = Nombres.MENSAJE) String nombre) {
		service.eliminarTopico(nombre);
		return ResponseEntity.noContent().build();
	}

	// ---------- Brokers ----------

	@GetMapping("/brokers")
	public List<BrokerInfo> listarBrokers() {
		return service.listarBrokers();
	}

	@GetMapping("/brokers/{id}/config")
	public Map<String, String> configBroker(@PathVariable int id) {
		return service.configBroker(id);
	}

	@PutMapping("/brokers/{id}/config")
	public Map<String, String> modificarConfigBroker(@PathVariable int id, @Valid @RequestBody ModificarConfigRequest req) {
		return service.modificarConfigBroker(id, req.configuraciones());
	}

	// ---------- Consumer groups ----------

	@GetMapping("/consumer-groups")
	public List<ConsumerGroupResumen> listarGrupos() {
		return service.listarGrupos();
	}

	@GetMapping("/consumer-groups/{groupId}")
	public ConsumerGroupDetalle detalleGrupo(@PathVariable @NotBlank String groupId) {
		return service.detalleGrupo(groupId);
	}

	@DeleteMapping("/consumer-groups/{groupId}")
	public ResponseEntity<Void> eliminarGrupo(@PathVariable @NotBlank String groupId) {
		service.eliminarGrupo(groupId);
		return ResponseEntity.noContent().build();
	}
}
