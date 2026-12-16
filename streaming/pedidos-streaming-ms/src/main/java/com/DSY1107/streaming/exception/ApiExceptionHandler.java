package com.DSY1107.streaming.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.BrokerNotAvailableException;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.GroupNotEmptyException;
import org.apache.kafka.common.errors.InvalidConfigurationException;
import org.apache.kafka.common.errors.InvalidPartitionsException;
import org.apache.kafka.common.errors.InvalidReplicationFactorException;
import org.apache.kafka.common.errors.InvalidRequestException;
import org.apache.kafka.common.errors.InvalidTopicException;
import org.apache.kafka.common.errors.PolicyViolationException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

/** Traduce errores a respuestas claras: 400 validacion, 404, 409 conflicto, 503 sin broker, 502 rechazo de Kafka. */
@RestControllerAdvice
public class ApiExceptionHandler {

	public record ErrorRespuesta(int status, String error, Map<String, String> detalles) {
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ErrorRespuesta> cuerpoInvalido(MethodArgumentNotValidException ex) {
		Map<String, String> detalles = new LinkedHashMap<>();
		ex.getBindingResult().getAllErrors().forEach(e -> detalles.putIfAbsent(
				e instanceof FieldError f ? f.getField() : e.getObjectName(), String.valueOf(e.getDefaultMessage())));
		return responder(HttpStatus.BAD_REQUEST, "Parametros invalidos", detalles);
	}

	@ExceptionHandler(HandlerMethodValidationException.class)
	ResponseEntity<ErrorRespuesta> parametroInvalido(HandlerMethodValidationException ex) {
		Map<String, String> detalles = new LinkedHashMap<>();
		ex.getAllValidationResults().forEach(r -> r.getResolvableErrors().forEach(e -> detalles.putIfAbsent(
				String.valueOf(r.getMethodParameter().getParameterName()), String.valueOf(e.getDefaultMessage()))));
		return responder(HttpStatus.BAD_REQUEST, "Parametros invalidos", detalles);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ErrorRespuesta> jsonInvalido(HttpMessageNotReadableException ex) {
		return responder(HttpStatus.BAD_REQUEST, "Cuerpo JSON invalido", Map.of());
	}

	@ExceptionHandler({UnknownTopicOrPartitionException.class, GroupIdNotFoundException.class, BrokerNotAvailableException.class})
	ResponseEntity<ErrorRespuesta> noEncontrado(KafkaException ex) {
		return responder(HttpStatus.NOT_FOUND, ex.getMessage(), Map.of());
	}

	/** GroupNotEmpty: el grupo tiene consumidores activos y el broker no deja borrarlo. */
	@ExceptionHandler({TopicExistsException.class, GroupNotEmptyException.class})
	ResponseEntity<ErrorRespuesta> conflicto(KafkaException ex) {
		return responder(HttpStatus.CONFLICT, ex.getMessage(), Map.of());
	}

	/** Kafka valida lo que el DTO no puede saber: replicas mayor a brokers, config desconocida, etc. */
	@ExceptionHandler({InvalidTopicException.class, InvalidPartitionsException.class, InvalidReplicationFactorException.class,
			InvalidConfigurationException.class, InvalidRequestException.class, PolicyViolationException.class})
	ResponseEntity<ErrorRespuesta> rechazoPorParametros(KafkaException ex) {
		return responder(HttpStatus.BAD_REQUEST, "Kafka rechazo los parametros", Map.of("causa", String.valueOf(ex.getMessage())));
	}

	@ExceptionHandler(TimeoutException.class)
	ResponseEntity<ErrorRespuesta> sinBroker(TimeoutException ex) {
		return responder(HttpStatus.SERVICE_UNAVAILABLE, "Kafka no responde", Map.of());
	}

	@ExceptionHandler(KafkaException.class)
	ResponseEntity<ErrorRespuesta> rechazada(KafkaException ex) {
		return responder(HttpStatus.BAD_GATEWAY, "Kafka rechazo la operacion", Map.of("causa", String.valueOf(ex.getMessage())));
	}

	private ResponseEntity<ErrorRespuesta> responder(HttpStatus status, String error, Map<String, String> detalles) {
		return ResponseEntity.status(status).body(new ErrorRespuesta(status.value(), error, detalles));
	}
}
