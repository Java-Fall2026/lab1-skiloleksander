package ua.rental.storage;

import java.nio.file.Path;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public enum DataFormat {
    JSON, YAML;

    private static final Logger log = LoggerFactory.getLogger(DataFormat.class);

    public static DataFormat fromPath(Path file) {
        if (file == null || file.getFileName() == null) {
            log.error("Cannot determine data format: file path is null or has no file name");
            throw new IllegalArgumentException("File path must contain a file name");
        }
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".json")) {
            return JSON;
        } else if (name.endsWith(".yaml") || name.endsWith(".yml")) {
            return YAML;
        } else {
            log.error("Unsupported file format for '{}': expected .json, .yaml, or .yml", file);
            throw new IllegalArgumentException("File format should be .json or .yaml/.yml");
        }
    }
}
