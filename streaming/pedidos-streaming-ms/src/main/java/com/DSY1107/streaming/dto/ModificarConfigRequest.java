package com.DSY1107.streaming.dto;

import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

/** Configuracion dinamica de un broker; valor null = volver al default. */
public record ModificarConfigRequest(@NotEmpty Map<@NotBlank String, String> configuraciones) {
}
