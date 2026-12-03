package com.DSY1107.streaming.dto;

import java.util.List;

public record ConsumerGroupDetalle(String groupId, String estado, Integer coordinador, List<MiembroInfo> miembros,
		List<OffsetGrupo> offsets, long lagTotal) {
}
