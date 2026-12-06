package ua.rental.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.Comparator;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Validator;
import jakarta.validation.ConstraintViolation;
import ua.rental.exception.BadRequestException;
import ua.rental.exception.UnsupportedMediaTypeException;
import ua.rental.util.RentalUtils;
import ua.rental.exception.ValidationException;

public class JsonSupport {
    private final ObjectMapper mapper;
    private final Validator validator;

    public JsonSupport(ObjectMapper mapper, Validator validator) {
        RentalUtils.requireNotNull(mapper, "mapper");
        RentalUtils.requireNotNull(validator, "validator");
        this.mapper = mapper;
        this.validator = validator;
    }

    public <T> T readValid(HttpServletRequest request, Class<T> type) throws IOException {
        String contentType = request.getContentType();
        if (contentType == null) {
            throw new UnsupportedMediaTypeException("Content-Type must be application/json");
        }
        String mediaType = contentType.split(";")[0].trim();
        if (!"application/json".equalsIgnoreCase(mediaType)) {
            throw new UnsupportedMediaTypeException("Unsupported Content-Type: " + contentType);
        }

        T value = mapper.readValue(request.getInputStream(), type);
        if (value == null) {
            throw new BadRequestException("Request body must not be empty");
        }

        Set<ConstraintViolation<T>> violations = validator.validate(value);
        if (!violations.isEmpty()) {
            List<ViolationField> details = violations.stream()
                .map(v -> new ViolationField(
                    v.getPropertyPath().toString().isEmpty() ? "object" : v.getPropertyPath().toString(),
                    v.getMessage()
                ))
                .sorted(Comparator.comparing(ViolationField::field)
                                  .thenComparing(ViolationField::message))
                .toList();
            throw new ValidationException("Request body validation failed", details);
        }
        return value;
    }

    public <T> void write(HttpServletResponse response, int status, T body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json; charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        mapper.writeValue(response.getOutputStream(), body);
    }
}
