package com.DSY1107.streaming.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.InvalidReplicationFactorException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.DSY1107.streaming.dto.TopicoDetalle;
import com.DSY1107.streaming.service.KafkaAdminService;

@WebMvcTest(KafkaAdminController.class)
class KafkaAdminControllerTest {

	@Autowired
	MockMvc mvc;

	@MockBean
	KafkaAdminService service;

	private ResultActions enviar(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String json) throws Exception {
		return mvc.perform(req.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	@Test
	void creaTopicoValido() throws Exception {
		when(service.crearTopico(any())).thenReturn(new TopicoDetalle("demo-admin", false, List.of(), Map.of()));
		enviar(post("/api/kafka/admin/topics"),
				"{\"nombre\":\"demo-admin\",\"particiones\":3,\"replicas\":1,\"configuraciones\":{\"retention.ms\":\"60000\"}}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.nombre").value("demo-admin"));
	}

	@Test
	void rechazaNombreVacioYParticionesCero() throws Exception {
		enviar(post("/api/kafka/admin/topics"), "{\"nombre\":\"\",\"particiones\":0,\"replicas\":1}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles.nombre").exists())
				.andExpect(jsonPath("$.detalles.particiones").exists());
		verify(service, never()).crearTopico(any());
	}

	@Test
	void rechazaPrefijoInterno() throws Exception {
		enviar(post("/api/kafka/admin/topics"), "{\"nombre\":\"__hack\",\"particiones\":1,\"replicas\":1}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles.nombre").exists());
		mvc.perform(delete("/api/kafka/admin/topics/__consumer_offsets")).andExpect(status().isBadRequest());
	}

	@Test
	void topicoDuplicadoDa409() throws Exception {
		when(service.crearTopico(any())).thenThrow(new TopicExistsException("Topic 'demo' already exists."));
		enviar(post("/api/kafka/admin/topics"), "{\"nombre\":\"demo\",\"particiones\":1,\"replicas\":1}")
				.andExpect(status().isConflict());
	}

	@Test
	void replicasMayorQueBrokersDa400() throws Exception {
		when(service.crearTopico(any())).thenThrow(new InvalidReplicationFactorException("Replication factor: 3 larger than available brokers: 1."));
		enviar(post("/api/kafka/admin/topics"), "{\"nombre\":\"demo\",\"particiones\":1,\"replicas\":3}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles.causa").exists());
	}

	@Test
	void eliminarTopicoInexistenteDa404() throws Exception {
		doThrow(new UnknownTopicOrPartitionException("no existe")).when(service).eliminarTopico("x");
		mvc.perform(delete("/api/kafka/admin/topics/x")).andExpect(status().isNotFound());
	}

	@Test
	void brokerCaidoDa503() throws Exception {
		when(service.listarTopicos(false)).thenThrow(new TimeoutException("sin respuesta"));
		mvc.perform(get("/api/kafka/admin/topics")).andExpect(status().isServiceUnavailable());
	}

	@Test
	void modificarSinConfiguracionesDa400() throws Exception {
		enviar(put("/api/kafka/admin/topics/demo"), "{\"configuraciones\":{}}")
				.andExpect(status().isBadRequest());
		verify(service, never()).modificarTopico(any(), any());
	}

	@Test
	void grupoInexistenteDa404() throws Exception {
		when(service.detalleGrupo("fantasma")).thenThrow(new GroupIdNotFoundException("no existe"));
		mvc.perform(get("/api/kafka/admin/consumer-groups/fantasma")).andExpect(status().isNotFound());
	}

	@Test
	void modificarSoloParticionesEsValido() throws Exception {
		when(service.modificarTopico(any(), any())).thenReturn(new TopicoDetalle("demo", false, List.of(), Map.of()));
		enviar(put("/api/kafka/admin/topics/demo"), "{\"particiones\":6}")
				.andExpect(status().isOk());
	}

	@Test
	void brokerInexistenteDa404() throws Exception {
		when(service.configBroker(9)).thenThrow(new org.apache.kafka.common.errors.BrokerNotAvailableException("no existe"));
		mvc.perform(get("/api/kafka/admin/brokers/9/config")).andExpect(status().isNotFound());
	}

	@Test
	void modificarConfigBrokerSinClavesDa400() throws Exception {
		enviar(put("/api/kafka/admin/brokers/1/config"), "{\"configuraciones\":{}}")
				.andExpect(status().isBadRequest());
	}
}
