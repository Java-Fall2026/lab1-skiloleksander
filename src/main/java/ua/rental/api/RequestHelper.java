package ua.rental.api;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import ua.rental.exception.BadRequestException;
import ua.rental.exception.NotFoundException;
import ua.rental.repository.SortOrder;

import java.net.URLEncoder;

public class RequestHelper {
    private RequestHelper() {}

    public static Optional<String> extractId(HttpServletRequest req) {
        String pathInfo = req.getPathInfo();
        if (pathInfo == null || pathInfo.equals("/")) {
            return Optional.empty();
        }
        String segment = pathInfo.substring(1);
        if (segment.isBlank() || segment.contains("/")) {
            throw new NotFoundException("Invalid resource path: " + req.getRequestURI());
        }
        return Optional.of(segment);
    }

    public static String encodePathSegment(String segment) {
        return URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20");
    }

    public static SortOrder parseSortOrder(String raw) {
        if (raw == null) {
            return SortOrder.ASC;
        }
        if (raw.isBlank()) {
            throw new BadRequestException("Parameter 'order' must not be blank. Expected ASC or DESC");
        }
        try {
            return SortOrder.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid sort order: " + raw + ". Expected ASC or DESC");
        }
    }

    public static Integer parseOptionalInt(String raw, String paramName) {
        if (raw == null) {
            return null;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new BadRequestException("Parameter '" + paramName + "' must be an integer, got: " + raw);
        }
    }

    public static Double parseOptionalDouble(String raw, String paramName) {
        if (raw == null) {
            return null;
        }
        try {
            double value = Double.parseDouble(raw.trim());
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                throw new BadRequestException("Parameter '" + paramName + "' must be a finite number");
            }
            return value;
        } catch (NumberFormatException e) {
            throw new BadRequestException("Parameter '" + paramName + "' must be a number, got: " + raw);
        }
    }

    public static Integer parseLimit(String raw) {
        Integer limit = parseOptionalInt(raw, "limit");
        if (limit != null && limit <= 0) {
            throw new BadRequestException("Parameter 'limit' must be positive, got: " + limit);
        }
        return limit;
    }

    public static Integer parseOffset(String raw) {
        Integer offset = parseOptionalInt(raw, "offset");
        if (offset != null && offset < 0) {
            throw new BadRequestException("Parameter 'offset' must be non-negative, got: " + offset);
        }
        return offset;
    }

    public static <T> List<T> paginate(List<T> items, Integer limit, Integer offset) {
        int skip = offset == null ? 0 : offset;
        Stream<T> stream = items.stream().skip(skip);
        if (limit != null) {
            stream = stream.limit(limit);
        }
        return stream.toList();
    }
}
