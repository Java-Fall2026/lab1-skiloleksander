package ua.rental.api;

import java.util.List;

public record ApiError(int status, String error, String message, String path, List<ViolationField> violations) {
    public ApiError {}
}
