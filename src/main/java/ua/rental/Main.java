package ua.rental;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import ua.rental.api.ApiServer;
import ua.rental.model.Car;
import ua.rental.model.Payment;
import ua.rental.repository.CarRepository;
import ua.rental.repository.PaymentRepository;
import ua.rental.storage.DataLoader;
import ua.rental.storage.FileStorage;
import ua.rental.storage.LoadResult;
import ua.rental.util.RentalUtils;

/**
 * Main application entry point for the Car Rental REST API server.
 * Reads server port and file paths from {@code app.properties}, loads initial
 * repositories via {@link DataLoader}, starts {@link ApiServer}, and registers
 * a JVM shutdown hook to stop the server and persist both repositories via {@link FileStorage}.
 */
public class Main {
    private static final Logger log = LoggerFactory.getLogger(Main.class);
    private static final String CONFIG_RESOURCE = "app.properties";

    /**
     * Loads application properties from the classpath resource {@code app.properties}.
     *
     * @return loaded {@link Properties} instance
     * @throws IOException if an I/O error occurs while reading the resource
     */
    public static Properties loadConfig() throws IOException {
        Properties properties = new Properties();
        try (InputStream input = Main.class.getClassLoader().getResourceAsStream(CONFIG_RESOURCE)) {
            if (input == null) {
                log.error("Configuration resource '{}' was not found on classpath", CONFIG_RESOURCE);
            }
            RentalUtils.requireNotNull(input, "configuration resource");
            properties.load(input);
        }
        log.info("Loaded configuration from '{}' ({} keys)", CONFIG_RESOURCE, properties.size());
        return properties;
    }

    /**
     * Reads a required file path property by key.
     *
     * @param properties configuration properties
     * @param key        required property key
     * @return resolved {@link Path}
     * @throws IllegalArgumentException if {@code properties} is null or the key is missing or blank
     */
    public static Path getRequiredPath(Properties properties, String key) {
        String value = getRequiredProperty(properties, key);
        return Path.of(value);
    }

    /**
     * Reads a required TCP port property by key.
     *
     * @param properties configuration properties
     * @param key        required property key
     * @return parsed port number in range 0..65535
     * @throws IllegalArgumentException if the key is missing, blank, non-numeric, or out of range
     */
    public static int getRequiredPort(Properties properties, String key) {
        String value = getRequiredProperty(properties, key);
        int port;
        try {
            port = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            log.error("Invalid port value '{}' for configuration key '{}'", value, key);
            throw new IllegalArgumentException(
                "Invalid port value for configuration key '" + key + "': " + value, e);
        }
        if (port < 0 || port > 65535) {
            log.error("Port value {} for configuration key '{}' is out of range [0..65535]", port, key);
        }
        RentalUtils.requireInRange(port, 0, 65535, "port (" + key + ")");
        return port;
    }

    private static String getRequiredProperty(Properties properties, String key) {
        if (properties == null) {
            log.error("Properties object cannot be null when reading key '{}'", key);
        }
        RentalUtils.requireNotNull(properties, "properties");
        if (key == null || key.isBlank()) {
            log.error("Configuration key cannot be null or blank");
        }
        RentalUtils.requireNotEmpty(key, "key");
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            log.error("Missing required configuration key: '{}'", key);
            throw new IllegalArgumentException("Missing required configuration key: " + key);
        }
        return value.trim();
    }

    /**
     * Starts the Car Rental HTTP API server using settings from {@code app.properties}.
     *
     * @param args command line arguments (not used)
     */
    public static void main(String[] args) {
        log.info("Starting Car Rental REST API application");

        // 1. Read configuration from app.properties
        System.out.println("=== 1. Читання конфігурації з app.properties ===");
        Properties config;
        try {
            config = loadConfig();
        } catch (IOException e) {
            log.error("Failed to load configuration: {}", e.getMessage(), e);
            System.out.println("Помилка читання конфігурації: " + e.getMessage());
            return;
        }

        int port = getRequiredPort(config, "server.port");
        Path carsPath = getRequiredPath(config, "data.cars");
        Path paymentsPath = getRequiredPath(config, "data.payment");
        Path carsExportPath = getRequiredPath(config, "data.cars.export");
        Path paymentsExportPath = getRequiredPath(config, "data.payment.export");

        System.out.println("Порт сервера (server.port): " + port);
        System.out.println("Шлях до файлу авто (data.cars): " + carsPath);
        System.out.println("Шлях до файлу платежів (data.payment): " + paymentsPath);
        System.out.println("Шлях для збереження авто (data.cars.export): " + carsExportPath);
        System.out.println("Шлях для збереження платежів (data.payment.export): " + paymentsExportPath);

        // 2. Load both repositories via DataLoader
        System.out.println("\n=== 2. Завантаження даних через DataLoader ===");
        CarRepository carRepository = new CarRepository();
        PaymentRepository paymentRepository = new PaymentRepository();

        try (ValidatorFactory validatorFactory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = validatorFactory.getValidator();
            DataLoader dataLoader = new DataLoader(validator);

            LoadResult carsResult = dataLoader.load(carsPath, Car.class, carRepository);
            printLoadSummary("Автомобілі", carsPath, carsResult);

            LoadResult paymentsResult = dataLoader.load(paymentsPath, Payment.class, paymentRepository);
            printLoadSummary("Платежі", paymentsPath, paymentsResult);
        }

        // 3. Start embedded Jetty server
        System.out.println("\n=== 3. Запуск HTTP-сервера ===");
        ApiServer apiServer = new ApiServer(port, carRepository, paymentRepository);
        try {
            apiServer.start();
        } catch (Exception e) {
            log.error("Failed to start API server: {}", e.getMessage(), e);
            System.out.println("Помилка запуску сервера: " + e.getMessage());
            try {
                apiServer.stop();
            } catch (Exception stopEx) {
                log.error("Failed to clean up server after startup failure", stopEx);
            }
            return;
        }

        String baseUrl = "http://localhost:" + apiServer.port();
        log.info("API server started at {}", baseUrl);
        System.out.println("Сервер запущено за адресою: " + baseUrl);
        System.out.println("Ендпоінт автомобілів: " + baseUrl + "/api/cars");
        System.out.println("Ендпоінт платежів: " + baseUrl + "/api/payments");
        System.out.println("Для зупинки сервера та збереження даних натисніть Ctrl+C.");

        // 4. Register shutdown hook to stop server and persist both repositories
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Shutdown signal received, stopping server and saving repositories");
            System.out.println("\n=== Зупинка сервера та збереження даних ===");
            try {
                apiServer.stop();
                System.out.println("Сервер успішно зупинено.");
            } catch (Exception e) {
                log.error("Error while stopping API server", e);
                System.out.println("Помилка під час зупинки сервера: " + e.getMessage());
            }

            saveRepository("автомобілів", carsExportPath, Car.class, carRepository.findAll());
            saveRepository("платежів", paymentsExportPath, Payment.class, paymentRepository.findAll());
            log.info("Shutdown completed");
        }, "api-server-shutdown"));
    }

    private static <T> void saveRepository(String label, Path targetPath, Class<T> type, List<T> items) {
        FileStorage<T> storage = new FileStorage<>(type);
        try {
            storage.save(targetPath, items);
            System.out.println("Збережено " + items.size() + " записів (" + label + ") у файл: " + targetPath);
        } catch (IOException e) {
            log.error("Failed to save {} to '{}': {}", type.getSimpleName(), targetPath, e.getMessage(), e);
            System.out.println("Не вдалося зберегти дані (" + label + ") у " + targetPath + ": " + e.getMessage());
        }
    }

    private static void printLoadSummary(String title, Path file, LoadResult result) {
        System.out.println("-- " + title + " [" + file + "] --");
        System.out.println("Прочитано: " + result.readCount()
            + ", додано: " + result.addedCount()
            + ", відкинуто: " + result.rejected().size());
        if (!result.rejected().isEmpty()) {
            System.out.println("Відкинуті записи:");
            for (String entry : result.rejected()) {
                System.out.println("  - " + entry);
            }
        }
    }
}
