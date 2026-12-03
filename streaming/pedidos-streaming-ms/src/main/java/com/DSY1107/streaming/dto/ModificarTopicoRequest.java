package com.DSY1107.streaming.dto;

import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

/** Valor null = volver la clave a su default del broker. */
public record ModificarTopicoRequest(@NotEmpty Map<@NotBlank String, String> configuraciones) {
}
