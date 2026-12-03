package com.DSY1107.streaming.dto;

import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/**
 * @param replicas        debe ser menor o igual a la cantidad de brokers (1 en el docker-compose local)
 * @param configuraciones opcionales, p. ej. retention.ms, cleanup.policy
 */
public record CrearTopicoRequest(
		@NotBlank @Pattern(regexp = Nombres.PATRON, message = Nombres.MENSAJE) String nombre,
		@NotNull @Positive @Max(100) Integer particiones,
		@NotNull @Positive @Max(Short.MAX_VALUE) Short replicas,
		Map<@NotBlank String, @NotBlank String> configuraciones) {
}
