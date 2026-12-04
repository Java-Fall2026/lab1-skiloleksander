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
import ua.rental.model.Car;
import ua.rental.model.CarStatus;
import ua.rental.model.Payment;
import ua.rental.repository.CarRepository;
import ua.rental.repository.PaymentRepository;
import ua.rental.storage.DataLoader;
import ua.rental.storage.FileStorage;
import ua.rental.storage.LoadResult;
import ua.rental.util.RentalUtils;

/**
 * Main application entry point demonstrating Lab 6 features:
 * reading configuration from {@code app.properties}, loading JSON and YAML files
 * with Jakarta Validation and rejection reporting, handling a broken file without crashing,
 * modifying repository state and exporting it, reloading exported data to verify equality,
 * and three-level SLF4J logging.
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
        return Path.of(value.trim());
    }

    /**
     * Runs the Lab 6 demonstration scenarios.
     *
     * @param args command line arguments (not used)
     */
    public static void main(String[] args) {
        log.info("Starting Lab 6 files, serialization, and validation demonstration");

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

        Path carsPath = getRequiredPath(config, "data.cars");
        Path paymentsPath = getRequiredPath(config, "data.payment");
        Path brokenPath = getRequiredPath(config, "data.broken");
        Path exportPath = getRequiredPath(config, "data.cars.export");

        System.out.println("Шлях до файлу авто (data.cars): " + carsPath);
        System.out.println("Шлях до файлу платежів (data.payment): " + paymentsPath);
        System.out.println("Шлях до битого файлу (data.broken): " + brokenPath);
        System.out.println("Шлях для експорту авто (data.cars.export): " + exportPath);

        try {
            getRequiredPath(config, "data.nonexistent");
        } catch (IllegalArgumentException e) {
            System.out.println("Перевірка відсутнього ключа конфігурації (перехоплено виключення): " + e.getMessage());
        }

        try (ValidatorFactory validatorFactory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = validatorFactory.getValidator();
            DataLoader dataLoader = new DataLoader(validator);

            // 2. Load both data files (JSON cars and YAML payments)
            System.out.println("\n=== 2. Завантаження файлів даних із валідацією та відбраковкою ===");
            CarRepository carRepo = new CarRepository();
            LoadResult carsResult = dataLoader.load(carsPath, Car.class, carRepo);
            printLoadReport("Автомобілі (JSON)", carsPath, carsResult);

            System.out.println("Валідні авто у CarRepository (" + carRepo.size() + "):");
            carRepo.findAll().forEach(Main::printCar);

            PaymentRepository paymentRepo = new PaymentRepository();
            LoadResult paymentsResult = dataLoader.load(paymentsPath, Payment.class, paymentRepo);
            printLoadReport("Платежі (YAML)", paymentsPath, paymentsResult);

            System.out.println("Валідні платежі у PaymentRepository (" + paymentRepo.size() + "):");
            paymentRepo.findAll().forEach(Main::printPayment);

            // 3. Attempt to load broken JSON file
            System.out.println("\n=== 3. Спроба завантажити синтаксично битий файл ===");
            CarRepository brokenRepo = new CarRepository();
            LoadResult brokenResult = dataLoader.load(brokenPath, Car.class, brokenRepo);
            printLoadReport("Битий файл (JSON)", brokenPath, brokenResult);
            System.out.println("Програма продовжує роботу після помилки читання битого файлу.");

            // 4. Modify repository contents and save to a new file
            System.out.println("\n=== 4. Зміна вмісту CarRepository та збереження у новий файл ===");
            List<Car> beforeModification = carRepo.findAll();
            if (!beforeModification.isEmpty()) {
                Car firstCar = beforeModification.get(0);
                carRepo.removeByIdentity(firstCar.getLicensePlate());
                System.out.println("Видалено авто з репозиторію: " + firstCar.getLicensePlate()
                    + " (" + firstCar.getModel() + ")");
            }

            Car newCar = Car.of("KI7777EX", "Honda Accord", 2024, 5200, CarStatus.AVAILABLE);
            carRepo.addIfAbsent(newCar);
            System.out.println("Додано нове авто до репозиторію: " + newCar.getLicensePlate()
                + " (" + newCar.getModel() + ", " + newCar.getYear() + " р.)");

            List<Car> modifiedCars = carRepo.findAll();
            FileStorage<Car> carStorage = new FileStorage<>(Car.class);
            try {
                carStorage.save(exportPath, modifiedCars);
                System.out.println("Збережено " + modifiedCars.size() + " авто у файл: " + exportPath);
            } catch (IOException e) {
                log.error("Failed to save exported cars to '{}': {}", exportPath, e.getMessage(), e);
                System.out.println("Не вдалося зберегти файл: " + e.getMessage());
                return;
            }

            // 5. Reload saved file and verify contents match
            System.out.println("\n=== 5. Повторне завантаження збереженого файлу ===");
            CarRepository reloadedCarRepo = new CarRepository();
            LoadResult reloadedResult = dataLoader.load(exportPath, Car.class, reloadedCarRepo);
            printLoadReport("Експортовані авто (JSON)", exportPath, reloadedResult);

            List<Car> reloadedCars = reloadedCarRepo.findAll();
            boolean contentsMatch = modifiedCars.equals(reloadedCars);
            System.out.println("Кількість авто до збереження: " + modifiedCars.size()
                + ", після повторного завантаження: " + reloadedCars.size());
            System.out.println("Вміст репозиторію до збереження та після повторного завантаження збігається: "
                + contentsMatch);

            // 6. Summary of SLF4J logging levels
            System.out.println("\n=== 6. Підсумок логування трьох рівнів (INFO, WARN, ERROR) ===");
            System.out.println("[INFO] Підсумки читання конфігурації, завантаження та збереження файлів залоговано на рівні INFO.");
            System.out.println("[WARN] Кожен відкинутий невалідний запис та дублікат залоговано окремим рядком на рівні WARN.");
            System.out.println("[ERROR] Помилки читання битого файлу та відсутнього ключа конфігурації залоговано на рівні ERROR.");
        }

        log.info("Lab 6 demonstration finished");
    }

    private static void printLoadReport(String title, Path file, LoadResult result) {
        System.out.println("\n-- " + title + " [" + file + "] --");
        System.out.println("Прочитано: " + result.readCount()
            + ", додано: " + result.addedCount()
            + ", відкинуто: " + result.rejected().size());
        if (result.rejected().isEmpty()) {
            System.out.println("Відкинутих записів немає.");
        } else {
            System.out.println("Відкинуті записи:");
            for (String rejectedEntry : result.rejected()) {
                System.out.println("   - " + rejectedEntry);
            }
        }
    }

    private static void printCar(Car car) {
        System.out.println("   " + car.getLicensePlate() + " | " + car.getModel()
            + " | " + car.getYear() + " р. | " + car.getMileage() + " км | " + car.getStatus());
    }

    private static void printPayment(Payment payment) {
        System.out.println("   " + payment.paymentId() + " | " + payment.paymentDate()
            + " | " + RentalUtils.formatMoney(payment.amount())
            + " | " + payment.paymentMethod()
            + " | клієнт: " + payment.rental().customer().lastName()
            + " (" + payment.rental().customer().driverLicense() + ")");
    }
}
