package com.DSY1107.streaming.dto;

/** Regla de nombres de topico de Kafka, sin el prefijo "__" reservado a topicos internos (__consumer_offsets). */
public final class Nombres {

	public static final String PATRON = "^(?!__)[A-Za-z0-9._-]{1,249}$";
	public static final String MENSAJE = "solo letras, numeros, '.', '_' o '-' (1-249), sin prefijo reservado '__'";

	private Nombres() {
	}
}
