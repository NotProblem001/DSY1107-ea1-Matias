package com.DSY1107.streaming.dto;

import java.util.List;

public record ParticionInfo(int particion, Integer lider, List<Integer> replicas, List<Integer> isr,
		long offsetInicio, long offsetFin) {
}
