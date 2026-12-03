package com.DSY1107.streaming.dto;

public record OffsetGrupo(String topico, int particion, long offsetConsumido, long offsetFin, long lag) {
}
