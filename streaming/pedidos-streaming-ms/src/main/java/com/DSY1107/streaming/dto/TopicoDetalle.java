package com.DSY1107.streaming.dto;

import java.util.List;
import java.util.Map;

/** configuracion: solo las claves que difieren del default del broker. */
public record TopicoDetalle(String nombre, boolean interno, List<ParticionInfo> particiones, Map<String, String> configuracion) {
}
