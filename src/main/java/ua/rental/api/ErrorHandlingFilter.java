package ua.rental.api;

import java.io.IOException;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.JsonProcessingException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ua.rental.exception.ValidationException;

import ua.rental.exception.BadRequestException;
import ua.rental.exception.ConflictException;
import ua.rental.exception.DuplicateIdentityException;
import ua.rental.exception.MethodNotAllowedException;
import ua.rental.exception.NotFoundException;
import ua.rental.exception.UnsupportedMediaTypeException;


public class ErrorHandlingFilter extends HttpFilter {
    private static final Logger log = LoggerFactory.getLogger(ErrorHandlingFilter.class);

    private final JsonSupport json;

    public ErrorHandlingFilter(JsonSupport json) {
        this.json = json;
    }

    @Override
    protected void doFilter(HttpServletRequest req, HttpServletResponse resp, FilterChain chain) throws IOException, ServletException {
        try {
            chain.doFilter(req, resp);
        } catch (ValidationException e) {
            writeError(resp, 400, "Bad Request", "Тіло запиту не пройшло валідацію", req, e.getViolations());
        } catch (BadRequestException | JsonProcessingException | IllegalArgumentException e) {
            writeError(resp, 400, "Bad Request", "Некоректний запит: " + e.getMessage(), req, List.of());
        } catch (NotFoundException e) {
            writeError(resp, 404, "Not Found", "Ресурс не знайдено", req, List.of());
        } catch (MethodNotAllowedException e) {
            writeError(resp, 405, "Method Not Allowed", "Метод не підтримується для цього шляху", req, List.of());
        } catch (DuplicateIdentityException | ConflictException e) {
            writeError(resp, 409, "Conflict", "Об'єкт із таким ідентифікатором уже існує", req, List.of());
        } catch (UnsupportedMediaTypeException e) {
            writeError(resp, 415, "Unsupported Media Type", "Підтримується лише Content-Type: application/json", req, List.of());
        } catch (Exception e) {
            log.error("Unexpected exception while handling {} {}", req.getMethod(), req.getRequestURI(), e);
            writeError(resp, 500, "Internal Server Error", "Внутрішня помилка сервера", req, List.of());
        }
    }

    private void writeError(HttpServletResponse resp, int status, String error, String message,
                            HttpServletRequest req, List<ViolationField> violations) throws IOException {
        ApiError body = new ApiError(status, error, message, req.getRequestURI(), violations);
        json.write(resp, status, body);
    }
}
