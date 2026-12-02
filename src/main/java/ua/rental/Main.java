package ua.rental;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ua.rental.model.Branch;
import ua.rental.model.Car;
import ua.rental.model.CarStatus;
import ua.rental.model.Customer;
import ua.rental.model.Payment;
import ua.rental.model.PaymentMethod;
import ua.rental.model.Rental;
import ua.rental.repository.CarRepository;
import ua.rental.repository.PaymentRepository;
import ua.rental.repository.SortOrder;
import ua.rental.util.CarLoader;
import ua.rental.util.RentalUtils;

/**
 * Main application entry point demonstrating Lab 5 features:
 * domain repositories, Comparable natural ordering, single- and multi-level Comparators,
 * identity sorting, TreeSet with a comparator inconsistent with equals, Stream API searches,
 * Optional handling without isPresent/get, grouping and aggregation, stream single-use behavior,
 * and multi-level SLF4J logging.
 */
public class Main {
    private static final Logger log = LoggerFactory.getLogger(Main.class);

    /**
     * Runs the Lab 5 demonstration scenarios.
     *
     * @param args command line arguments (not used)
     */
    public static void main(String[] args) {
        log.info("Starting Lab 5 Comparable, Comparator, and Stream API demonstration");

        // 1. Populate both domain repositories
        System.out.println("=== 1. Наповнення двох доменних репозиторіїв (CarRepository та PaymentRepository) ===");
        CarRepository carRepo = new CarRepository();
        PaymentRepository paymentRepo = new PaymentRepository();

        Path csvPath = Path.of("data/tests.csv");
        List<Car> loadedCars = CarLoader.loadCarsFromFile(csvPath);
        carRepo.addAll(loadedCars);

        Car extraToyota = Car.of("CE7592BD", "Toyota Camry", 2021, 18000, CarStatus.AVAILABLE);
        carRepo.addIfAbsent(extraToyota);

        System.out.println("Наповнено CarRepository (унікальних авто: " + carRepo.size() + "):");
        carRepo.findAll().forEach(Main::printCar);

        Customer customer1 = new Customer("DL987654", "Taras", "Shevchenko", LocalDate.of(1995, 8, 24));
        Customer customer2 = new Customer("DL123456", "Lesia", "Ukrainka", LocalDate.of(1998, 2, 25));
        Customer customer3 = new Customer("DL555777", "Ivan", "Franko", LocalDate.of(1990, 8, 27));

        Branch kyivBranch = new Branch("Kyiv-Central", "Kyiv, Vokzalna Square 1");
        Branch lvivBranch = new Branch("Lviv-Airport", "Lviv, Liubinska Street 168");

        Car rav4 = carRepo.findByIdentity("AA1234BC").orElse(extraToyota);
        Car octavia = carRepo.findByIdentity("KA5678CB").orElse(extraToyota);
        Car golf = carRepo.findByIdentity("BC9012EX").orElse(extraToyota);
        Car tucson = carRepo.findByIdentity("BH7890OE").orElse(extraToyota);
        Car megane = carRepo.findByIdentity("AX6789KM").orElse(extraToyota);

        Rental rental1 = Rental.of(rav4, customer1, kyivBranch, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 5));
        Rental rental2 = Rental.of(octavia, customer2, lvivBranch, LocalDate.of(2026, 5, 2), LocalDate.of(2026, 5, 7));
        Rental rental3 = Rental.of(golf, customer3, kyivBranch, LocalDate.of(2026, 5, 3), LocalDate.of(2026, 5, 6));
        Rental rental4 = Rental.of(tucson, customer1, lvivBranch, LocalDate.of(2026, 5, 10), LocalDate.of(2026, 5, 14));
        Rental rental5 = Rental.of(megane, customer2, kyivBranch, LocalDate.of(2026, 5, 10), LocalDate.of(2026, 5, 15));
        Rental rental6 = Rental.of(extraToyota, customer3, lvivBranch, LocalDate.of(2026, 5, 12), LocalDate.of(2026, 5, 16));

        paymentRepo.addAll(List.of(
            new Payment("PAY-003", rental1, 1250.75, LocalDate.of(2026, 5, 5), PaymentMethod.CREDIT_CARD),
            new Payment("PAY-001", rental2, 1250.25, LocalDate.of(2026, 5, 7), PaymentMethod.CASH),
            new Payment("PAY-005", rental3, 980.50, LocalDate.of(2026, 5, 6), PaymentMethod.DEBIT_CARD),
            new Payment("PAY-002", rental4, 2400.00, LocalDate.of(2026, 5, 12), PaymentMethod.CREDIT_CARD),
            new Payment("PAY-007", rental4, 600.00, LocalDate.of(2026, 5, 12), PaymentMethod.CREDIT_CARD),
            new Payment("PAY-006", rental5, 1500.00, LocalDate.of(2026, 5, 12), PaymentMethod.ONLINE),
            new Payment("PAY-004", rental6, 1750.40, LocalDate.of(2026, 5, 14), PaymentMethod.ONLINE)
        ));

        System.out.println("\nНаповнено PaymentRepository (платежів: " + paymentRepo.size() + "):");
        paymentRepo.findAll().forEach(Main::printPayment);

        // 2. Natural order and domain sorting criteria (including multi-level)
        System.out.println("\n=== 2. Сортування за природним порядком і доменними критеріями ===");

        List<Car> naturalCars = new ArrayList<>(carRepo.findAll());
        Collections.sort(naturalCars);
        System.out.println("-- Авто за природним порядком (Comparable — номерний знак ASC):");
        naturalCars.forEach(Main::printCar);

        List<Payment> naturalPayments = new ArrayList<>(paymentRepo.findAll());
        Collections.sort(naturalPayments);
        System.out.println("\n-- Платежі за природним порядком (Comparable — paymentId ASC):");
        naturalPayments.forEach(Main::printPayment);

        System.out.println("\n-- Авто за багаторівневим критерієм (рік DESC, потім пробіг ASC):");
        carRepo.findAllSortedByYearThenMileage().forEach(Main::printCar);

        System.out.println("\n-- Авто за моделлю (без урахування регістру, nullsLast):");
        carRepo.findAllSortedByModel().forEach(Main::printCar);

        System.out.println("\n-- Авто за статусом ASC, потім роком DESC:");
        carRepo.findAllSortedByStatusThenYear().forEach(Main::printCar);

        System.out.println("\n-- Платежі за сумою ASC (зверніть увагу на 1250.25 та 1250.75 — різниця < 1):");
        paymentRepo.findAllSortedByAmount().forEach(Main::printPayment);

        System.out.println("\n-- Платежі за багаторівневим критерієм (дата платежу DESC, потім сума ASC):");
        paymentRepo.findAllSortedByDateThenAmount().forEach(Main::printPayment);

        System.out.println("\n-- Платежі за прізвищем клієнта (ASC):");
        paymentRepo.findAllSortedByLastName().forEach(Main::printPayment);

        // 3. findAllSortedByIdentity in both directions
        System.out.println("\n=== 3. Сортування за ідентифікатором (findAllSortedByIdentity) в обидва боки ===");
        System.out.println("-- CarRepository (ASC):");
        carRepo.findAllSortedByIdentity(SortOrder.ASC).forEach(Main::printCar);

        System.out.println("-- CarRepository (DESC):");
        carRepo.findAllSortedByIdentity(SortOrder.DESC).forEach(Main::printCar);

        System.out.println("-- PaymentRepository (ASC):");
        paymentRepo.findAllSortedByIdentity(SortOrder.ASC).forEach(Main::printPayment);

        System.out.println("-- PaymentRepository (DESC):");
        paymentRepo.findAllSortedByIdentity(SortOrder.DESC).forEach(Main::printPayment);

        // 4. TreeSet with comparator inconsistent with equals
        System.out.println("\n=== 4. Поведінка TreeSet із компаратором, не узгодженим з equals ===");
        Car car2021A = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
        Car car2021B = Car.of("AX6789KM", "Renault Megane", 2021, 89000, CarStatus.AVAILABLE);
        System.out.println("Авто 1: " + car2021A.getLicensePlate() + " (" + car2021A.getModel() + ", " + car2021A.getYear() + ")");
        System.out.println("Авто 2: " + car2021B.getLicensePlate() + " (" + car2021B.getModel() + ", " + car2021B.getYear() + ")");
        System.out.println("car1.equals(car2) = " + car2021A.equals(car2021B));

        Set<Car> carsByYearOnly = new TreeSet<>(Comparator.comparingInt(Car::getYear));
        boolean addedFirst = carsByYearOnly.add(car2021A);
        boolean addedSecond = carsByYearOnly.add(car2021B);
        System.out.println("Додавання car1 у TreeSet(comparingInt(Car::getYear)): " + addedFirst);
        System.out.println("Додавання car2 у TreeSet(comparingInt(Car::getYear)): " + addedSecond);
        System.out.println("Розмір TreeSet після додавання двох різних авто одного року: " + carsByYearOnly.size());
        System.out.println("Вміст TreeSet:");
        carsByYearOnly.forEach(Main::printCar);

        // 5. Search by each implemented criterion
        System.out.println("\n=== 5. Пошук за кожним із реалізованих критеріїв ===");

        System.out.println("-- [CarRepository] Пошук авто, модель яких містить 'toyota':");
        carRepo.findByModelContaining("toyota").forEach(Main::printCar);

        System.out.println("-- [CarRepository] Топ-3 найновіших авто у діапазоні років [2020..2022]:");
        carRepo.findTopNewestByYearRange(2020, 2022, 3).forEach(Main::printCar);

        System.out.println("-- [CarRepository] Авто зі статусом AVAILABLE та пробігом <= 50000 км:");
        carRepo.findByStatusAndMaxMileage(CarStatus.AVAILABLE, 50000).forEach(Main::printCar);

        System.out.println("-- [CarRepository] Перше доступне авто за моделлю 'Toyota':");
        carRepo.findFirstAvailableByModel("Toyota").ifPresent(
            car -> System.out.println("   Знайдено (ifPresent): " + car.getLicensePlate() + " — " + car.getModel())
        );

        System.out.println("-- [PaymentRepository] Платежі клієнта з посвідченням 'DL987654':");
        paymentRepo.findByCustomerDrivingLicense("DL987654").forEach(Main::printPayment);

        System.out.println("-- [PaymentRepository] Платежі у діапазоні сум [1000.00..2000.00]:");
        paymentRepo.findByAmountRange(1000.0, 2000.0).forEach(Main::printPayment);

        System.out.println("-- [PaymentRepository] Унікальні оренди, оплачені через CREDIT_CARD 2026-05-12 (2 умови + distinct):");
        paymentRepo.findRentalsByPaymentMethodAndDate(PaymentMethod.CREDIT_CARD, LocalDate.of(2026, 5, 12)).forEach(
            r -> System.out.println("   Оренда: " + r.car().getLicensePlate() + " | клієнт: "
                + r.customer().firstName() + " " + r.customer().lastName()
                + " | період: " + r.startDate() + " .. " + r.endDate())
        );

        System.out.println("-- [PaymentRepository] Пошук платежу за ID 'PAY-002':");
        paymentRepo.findByPaymentId("PAY-002").ifPresent(
            p -> System.out.println("   Знайдено (ifPresent): " + p.paymentId() + " на суму " + RentalUtils.formatMoney(p.amount()))
        );

        // 6. Missing results: Optional unpacking via map, orElse, orElseGet, orElseThrow (no isPresent + get)
        System.out.println("\n=== 6. Результат, якого немає (розпакування Optional без isPresent/get) ===");

        Optional<Car> missingCar = carRepo.findFirstAvailableByModel("Tesla");
        String carMessage = missingCar
            .map(c -> c.getLicensePlate() + " — " + c.getModel())
            .orElse("Доступного авто моделі 'Tesla' не знайдено");
        System.out.println("Пошук 'Tesla' (map + orElse): " + carMessage);

        Optional<Payment> missingPayment = paymentRepo.findByPaymentId("PAY-999");
        String paymentMessage = missingPayment
            .map(p -> p.paymentId() + " (" + RentalUtils.formatMoney(p.amount()) + ")")
            .orElseGet(() -> "Платіж 'PAY-999' відсутній у репозиторії");
        System.out.println("Пошук 'PAY-999' (map + orElseGet): " + paymentMessage);

        try {
            missingPayment.orElseThrow(() -> new NoSuchElementException("Payment PAY-999 not found"));
        } catch (NoSuchElementException e) {
            System.out.println("Пошук 'PAY-999' (orElseThrow): перехоплено NoSuchElementException — " + e.getMessage());
        }

        // Empty list searches to also demonstrate WARN level logging for empty search results
        List<Car> noFerrari = carRepo.findByModelContaining("Ferrari");
        System.out.println("Пошук неіснуючої моделі 'Ferrari': знайдено " + noFerrari.size() + " авто.");

        // 7. Grouping and aggregation
        System.out.println("\n=== 7. Групування та агрегація ===");

        Map<CarStatus, List<Car>> carsByStatus = carRepo.groupByStatus();
        System.out.println("-- Групування авто за статусом (groupByStatus):");
        carsByStatus.forEach((status, list) ->
            System.out.println("   " + status + ": " + list.size() + " авто -> "
                + list.stream().map(Car::getLicensePlate).toList())
        );

        Map<CarStatus, Double> avgMileageByStatus = carRepo.averageMileageByStatus();
        System.out.println("-- Середній пробіг авто за статусом (averageMileageByStatus):");
        avgMileageByStatus.forEach((status, avg) ->
            System.out.printf("   %s: %.2f км%n", status, avg)
        );

        System.out.println("-- Загальний пробіг усіх авто (totalMileage): " + carRepo.totalMileage() + " км");

        Map<PaymentMethod, List<Payment>> paymentsByMethod = paymentRepo.groupByMethod();
        System.out.println("-- Групування платежів за методом оплати (groupByMethod):");
        paymentsByMethod.forEach((method, list) ->
            System.out.println("   " + method + ": " + list.size() + " платежів -> "
                + list.stream().map(Payment::paymentId).toList())
        );

        Map<PaymentMethod, Long> countByMethod = paymentRepo.countByMethod();
        System.out.println("-- Кількість платежів за методом оплати (countByMethod): " + countByMethod);

        System.out.println("-- Загальна сума всіх платежів (totalPaymentAmount): "
            + RentalUtils.formatMoney(paymentRepo.totalPaymentAmount()));

        // 8. Attempting to traverse a stream twice
        System.out.println("\n=== 8. Спроба використати стрім двічі ===");
        Stream<Car> carStream = carRepo.stream();
        long firstPassCount = carStream.count();
        System.out.println("Перший прохід стріму (count): " + firstPassCount + " елементів.");
        try {
            List<Car> secondPass = carStream.toList();
            System.out.println("Другий прохід: " + secondPass.size());
        } catch (IllegalStateException e) {
            log.error("Cannot reuse an already consumed stream: {}", e.getMessage(), e);
            System.out.println("Другий прохід стріму перехоплено (IllegalStateException): " + e.getMessage());
        }

        // 9. Explicit summary of all three SLF4J logging levels (INFO, WARN, ERROR)
        System.out.println("\n=== 9. Демонстрація логування трьох рівнів (INFO, WARN, ERROR) ===");
        System.out.println("[INFO] Усі успішні сортування, непорожні пошуки, групування й агрегації залоговані вище на рівні INFO.");
        System.out.println("[WARN] Порожні результати пошуку ('Tesla', 'PAY-999', 'Ferrari') залоговані вище на рівні WARN.");
        try {
            carRepo.findAllSorted(null);
        } catch (IllegalArgumentException e) {
            System.out.println("[ERROR] Некоректний виклик findAllSorted(null) залоговано на рівні ERROR та перехоплено: "
                + e.getMessage());
        }
        try {
            paymentRepo.findByPaymentId("   ");
        } catch (IllegalArgumentException e) {
            System.out.println("[ERROR] Некоректний виклик findByPaymentId(\"   \") залоговано на рівні ERROR та перехоплено: "
                + e.getMessage());
        }

        log.info("Lab 5 demonstration finished successfully");
    }

    private static void printCar(Car c) {
        System.out.println("   " + c.getLicensePlate() + " | " + c.getModel()
            + " | " + c.getYear() + " р. | " + c.getMileage() + " км | " + c.getStatus());
    }

    private static void printPayment(Payment p) {
        System.out.println("   " + p.paymentId() + " | " + p.paymentDate()
            + " | " + RentalUtils.formatMoney(p.amount())
            + " | " + p.paymentMethod()
            + " | клієнт: " + p.rental().customer().lastName()
            + " (" + p.rental().customer().driverLicense() + ")");
    }
}
