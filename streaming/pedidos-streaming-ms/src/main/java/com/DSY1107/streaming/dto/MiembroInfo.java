package com.DSY1107.streaming.dto;

import java.util.List;

/** asignaciones en formato "topico-particion". */
public record MiembroInfo(String memberId, String clientId, String host, List<String> asignaciones) {
}
