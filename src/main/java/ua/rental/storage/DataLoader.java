package ua.rental.storage;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import ua.rental.exception.DuplicateIdentityException;
import ua.rental.repository.GenericRepository;
import ua.rental.util.RentalUtils;

import java.io.IOException;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DataLoader {
    private final Validator validator;

    private static final Logger log = LoggerFactory.getLogger(DataLoader.class);

    public DataLoader(Validator validator) {
        if (validator == null) {
            log.error("Validator cannot be null when creating DataLoader");
        }
        RentalUtils.requireNotNull(validator, "validator");
        this.validator = validator;
    }

    public <T> LoadResult load(Path file, Class<T> type, GenericRepository<T> repository) {
        if (file == null || type == null || repository == null) {
            log.error("Invalid null argument passed to DataLoader.load: file={}, type={}, repository={}", file, type, repository);
        }
        RentalUtils.requireNotNull(file, "file path");
        RentalUtils.requireNotNull(type, "type");
        RentalUtils.requireNotNull(repository, "repository");

        FileStorage<T> storage = new FileStorage<>(type);
        List<T> list;

        try {
            list = storage.load(file);
        } catch (IOException e) {
            log.error("Failed to read file '{}' (read = 0, added = 0, rejected = 1): {}", file, e.getMessage());
            return new LoadResult(0, 0, List.of("File error (" + file.getFileName() + "): " + e.getMessage()));
        }

        int addedCount = 0;
        List<String> rejected = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            int recordNumber = i + 1;
            T item = list.get(i);

            if (item == null) {
                rejected.add("#" + recordNumber + " object: null record");
                log.warn("Rejected record #{} from '{}': null record", recordNumber, file);
                continue;
            }

            Set<ConstraintViolation<T>> violations = validator.validate(item);
            if (!violations.isEmpty()) {
                String details = violations.stream().map(v ->
                    (v.getPropertyPath().toString().isEmpty() ? "object" : v.getPropertyPath().toString()) + ": " + v.getMessage())
                .sorted().collect(Collectors.joining("; "));

                rejected.add("#" + recordNumber + " " + details);
                log.warn("Rejected record #{} from '{}': {}", recordNumber, file, details);
                continue;
            }

            try {
                repository.add(item);
                addedCount++;
            } catch (DuplicateIdentityException e) {
                rejected.add("#" + recordNumber + " duplicate: " + e.getMessage());
                log.warn("Rejected record #{} from '{}': {}", recordNumber, file, e.getMessage());
            }
        }

        log.info("Finished loading '{}': read = {}, added = {}, rejected = {}", file, list.size(), addedCount, rejected.size());
        return new LoadResult(list.size(), addedCount, rejected);
    }
}