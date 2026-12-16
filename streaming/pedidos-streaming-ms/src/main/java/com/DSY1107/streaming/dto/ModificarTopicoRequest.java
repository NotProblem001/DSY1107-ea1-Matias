package com.DSY1107.streaming.dto;

import java.util.Map;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

/**
 * @param configuraciones claves a cambiar; valor null = volver al default del broker
 * @param particiones     nuevo total de particiones (Kafka solo permite aumentarlas)
 */
public record ModificarTopicoRequest(Map<@NotBlank String, String> configuraciones, @Positive Integer particiones) {

	@AssertTrue(message = "indique configuraciones o particiones")
	public boolean isAlgoQueModificar() {
		return particiones != null || (configuraciones != null && !configuraciones.isEmpty());
	}
}
