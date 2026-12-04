package ua.rental.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.type.CollectionType;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import ua.rental.util.RentalUtils;

public class FileStorage<T> {
    private static final Logger log = LoggerFactory.getLogger(FileStorage.class);

    private final Class<T> type;
    private final ObjectMapper jsonMapper;
    private final ObjectMapper yamlMapper;

    public FileStorage(Class<T> type) {
        if (type == null) {
            log.error("Entity class type cannot be null when creating FileStorage");
        }
        RentalUtils.requireNotNull(type, "type");
        this.type = type;
        this.jsonMapper = configure(new ObjectMapper());
        this.yamlMapper = configure(new ObjectMapper(new YAMLFactory()));
    }

    private static ObjectMapper configure(ObjectMapper mapper) {
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return mapper;
    }

    private ObjectMapper mapperFor(Path file) {
        if (file == null) {
            log.error("File path cannot be null in FileStorage");
        }
        RentalUtils.requireNotNull(file, "file path");
        return switch (DataFormat.fromPath(file)) {
            case JSON -> jsonMapper;
            case YAML -> yamlMapper;
        };
    }

    public List<T> load(Path file) throws IOException {
        ObjectMapper mapper = mapperFor(file);
        CollectionType listType = mapper.getTypeFactory().constructCollectionType(List.class, type);
        List<T> items = mapper.readValue(file.toFile(), listType);
        if (items == null) {
            log.warn("File '{}' contained null payload for type {}; returning empty list", file, type.getSimpleName());
            return List.of();
        }
        log.info("Loaded {} records of type {} from '{}'", items.size(), type.getSimpleName(), file);
        return items;
    }

    public void save(Path file, List<T> items) throws IOException {
        if (file == null || items == null) {
            log.error("Invalid null argument passed to FileStorage.save: file={}, items={}", file, items);
        }
        RentalUtils.requireNotNull(file, "file path");
        RentalUtils.requireNotNull(items, "items list");
        ObjectMapper mapper = mapperFor(file);
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), items);
        if (items.isEmpty()) {
            log.warn("Saved empty list of type {} to '{}'", type.getSimpleName(), file);
        } else {
            log.info("Saved {} records of type {} to '{}'", items.size(), type.getSimpleName(), file);
        }
    }
}
