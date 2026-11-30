package cl.duoc.pedidos360.kafkaadmin;

import static org.springframework.http.HttpStatus.*;

import org.apache.kafka.common.errors.*;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice(assignableTypes = KafkaAdminController.class)
class KafkaAdminAdvice {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ProblemDetail> status(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode())
                .body(ProblemDetail.forStatusAndDetail(e.getStatusCode(), e.getReason()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ProblemDetail> malformedBody() {
        return status(new ResponseStatusException(BAD_REQUEST, "Invalid or missing request body"));
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> kafka(ApiException e) { return status(translate(e)); }

    static ResponseStatusException translate(Throwable cause) {
        if (cause instanceof UnknownTopicOrPartitionException || cause instanceof UnknownTopicIdException
                || cause instanceof GroupIdNotFoundException) {
            return new ResponseStatusException(NOT_FOUND, "Kafka resource not found");
        }
        if (cause instanceof TopicExistsException || cause instanceof UnsupportedVersionException
                || cause instanceof TopicDeletionDisabledException) {
            return new ResponseStatusException(CONFLICT, "Kafka operation conflicts with the resource or broker capabilities");
        }
        if (cause instanceof AuthorizationException) {
            return new ResponseStatusException(FORBIDDEN, "Kafka denied this operation");
        }
        if (cause instanceof InvalidPartitionsException || cause instanceof InvalidReplicationFactorException
                || cause instanceof InvalidConfigurationException || cause instanceof InvalidTopicException
                || cause instanceof InvalidGroupIdException || cause instanceof PolicyViolationException) {
            return new ResponseStatusException(BAD_REQUEST, "Kafka rejected the requested parameters");
        }
        if (cause instanceof TimeoutException) {
            return new ResponseStatusException(GATEWAY_TIMEOUT, "Kafka operation timed out");
        }
        if (cause instanceof RetriableException) {
            return new ResponseStatusException(SERVICE_UNAVAILABLE, "Kafka is temporarily unavailable");
        }
        return new ResponseStatusException(BAD_GATEWAY, "Kafka operation failed");
    }
}
