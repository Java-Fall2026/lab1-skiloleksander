package ua.rental;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotNull;

import ua.rental.api.ApiError;
import ua.rental.api.ApiServer;
import ua.rental.exception.DuplicateIdentityException;
import ua.rental.exception.InvalidDataException;
import ua.rental.model.Branch;
import ua.rental.model.Car;
import ua.rental.model.CarStats;
import ua.rental.model.CarStatus;
import ua.rental.model.Customer;
import ua.rental.model.Payment;
import ua.rental.model.PaymentMethod;
import ua.rental.model.PaymentStats;
import ua.rental.model.Rental;
import ua.rental.repository.CarRepository;
import ua.rental.repository.GenericRepository;
import ua.rental.repository.PaymentRepository;
import ua.rental.repository.SortOrder;
import ua.rental.storage.DataFormat;
import ua.rental.storage.DataLoader;
import ua.rental.storage.FileStorage;
import ua.rental.storage.LoadResult;
import ua.rental.storage.ObjectMapperFactory;
import ua.rental.util.CarLoader;
import ua.rental.util.RentalUtils;
import ua.rental.validator.ValidPaymentDate;

class RentalTest {
    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void tearDownValidator() {
        if (validatorFactory != null) {
            validatorFactory.close();
        }
    }
    @Test
    @DisplayName("Should create Car successfully with valid parameters")
    void shouldCreateCar() {
        Car car = Car.of("CE7592BD", "Toyota Supra", 2020, 35000, CarStatus.AVAILABLE);

        assertEquals("CE7592BD", car.getLicensePlate());
        assertEquals("Toyota Supra", car.getModel());
        assertEquals(2020, car.getYear());
        assertEquals(35000, car.getMileage());
        assertEquals(CarStatus.AVAILABLE, car.getStatus());
    }

    @Test
    @DisplayName("Should parse valid CSV line into Car object")
    void shouldParseCarFromCSV() throws InvalidDataException {
        String csvLine = "AA1234BC,Toyota RAV4,2021,45000,AVAILABLE";
        Car car = CarLoader.parseCarFromLine(csvLine, 2);

        assertNotNull(car);
        assertEquals("AA1234BC", car.getLicensePlate());
        assertEquals("Toyota RAV4", car.getModel());
        assertEquals(2021, car.getYear());
        assertEquals(45000, car.getMileage());
        assertEquals(CarStatus.AVAILABLE, car.getStatus());
    }

    @Test
    @DisplayName("Should throw InvalidDataException when mileage is non-numeric")
    void shouldThrowWhenMileageIsNonNumeric() {
        String csvLine = "KA1111AA,Nissan Qashqai,2020,forty-thousand,AVAILABLE";

        InvalidDataException ex = assertThrows(
            InvalidDataException.class,
            () -> CarLoader.parseCarFromLine(csvLine, 3)
        );
        assertInstanceOf(NumberFormatException.class, ex.getCause());
    }

    @Test
    @DisplayName("Should throw InvalidDataException when status is invalid")
    void shouldThrowWhenStatusIsInvalid() {
        String csvLine = "BC2222BB,Mazda 6,2019,75000,BROKEN";

        InvalidDataException ex = assertThrows(
            InvalidDataException.class,
            () -> CarLoader.parseCarFromLine(csvLine, 5)
        );
        assertInstanceOf(IllegalArgumentException.class, ex.getCause());
    }

    @Test
    @DisplayName("Should throw InvalidDataException when year is out of range")
    void shouldThrowWhenYearIsOutOfRange() {
        String csvLine = "AA3333CC,Peugeot 308,1885,50000,AVAILABLE";

        InvalidDataException ex = assertThrows(
            InvalidDataException.class,
            () -> CarLoader.parseCarFromLine(csvLine, 7)
        );
        assertInstanceOf(IllegalArgumentException.class, ex.getCause());
    }

    @Test
    @DisplayName("Should throw InvalidDataException when wrong count of columns")
    void shouldThrowWhenWrongCountOfColumns() {
        String csvLine = "AI5555EE,Audi A4,2021";

        assertThrows(InvalidDataException.class, () -> CarLoader.parseCarFromLine(csvLine, 11));
    }

    @Test
    @DisplayName("Should correctly calculate car age in years")
    void shouldCalculateCarAge() {
        Car car = Car.of("CE7592BD", "Toyota Supra", 2020, 35000, CarStatus.AVAILABLE);
        int expectedAge = LocalDate.now().getYear() - 2020;

        assertEquals(expectedAge, RentalUtils.carAgeYears(car));
    }

    @Test
    @DisplayName("Should correctly calculate rental days and payment fee")
    void shouldCalculateRentalDaysAndFee() {
        Car car = Car.of("CE7592BD", "Toyota Supra", 2020, 35000, CarStatus.AVAILABLE);
        Branch branch = new Branch("Kyiv-Central", "Kyiv, Vokzalna Square 1");
        Customer customer = new Customer("DL987654", "Taras", "Shevchenko", LocalDate.of(1995, 8, 24));
        Rental rental = Rental.of(car, customer, branch, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 6));

        assertEquals(5, RentalUtils.rentalDays(rental));
        assertEquals(37.5, RentalUtils.calculateFee(PaymentMethod.CREDIT_CARD, 2500.0), 0.001);
        assertEquals(55.0, RentalUtils.calculateFee(PaymentMethod.ONLINE, 2500.0), 0.001);
    }

    @Test 
    @DisplayName("Should add and find item by identity")
    void shouldFindItemByIdentity() {
        GenericRepository<Car> carRepo = new GenericRepository<>("CarRepository", car -> car.getLicensePlate());
        Car car = Car.of("CE7592BD", "Toyota Supra", 2020, 35000, CarStatus.AVAILABLE);
        carRepo.add(car);

        assertEquals(Optional.of(car), carRepo.findByIdentity("CE7592BD"));
    }

    @Test 
    @DisplayName("Should return null if identity doesn't exist")
    void shouldReturnNull() {
        GenericRepository<Car> carRepo = new GenericRepository<>("CarRepository", car -> car.getLicensePlate());
        
        assertEquals(Optional.empty(), carRepo.findByIdentity("CE7592BD"));
    }

    @Test
    @DisplayName("Should throw DuplicateIdentityException with adding same ID")
    void shouldThrowDuplicateIdentityException() {
        GenericRepository<Car> carRepo = new GenericRepository<>("CarRepository", car -> car.getLicensePlate());
        Car car = Car.of("CE7592BD", "Toyota Supra", 2020, 35000, CarStatus.AVAILABLE);
        carRepo.add(car);

        assertThrows(DuplicateIdentityException.class, () -> carRepo.add(car));
    }

    @Test 
    @DisplayName("Should return false when adding duplicate and size doesn't change")
    void shouldReturnFalse() {
        GenericRepository<Car> carRepo = new GenericRepository<>("CarRepository", car -> car.getLicensePlate());
        Car car = Car.of("CE7592BD", "Toyota Supra", 2020, 35000, CarStatus.AVAILABLE);
        carRepo.add(car);
        int size = carRepo.size();
        carRepo.addIfAbsent(car);

        assertFalse(carRepo.addIfAbsent(car));
        assertEquals(size, carRepo.size());
    }

    @Test 
    @DisplayName("Should correctly remove by identity")
    void shouldRemoveByIdentity() {
        GenericRepository<Car> carRepo = new GenericRepository<>("CarRepository", car -> car.getLicensePlate());
        Car car1 = Car.of("CE7592BD", "Toyota Supra", 2020, 35000, CarStatus.AVAILABLE);
        Car car2 = Car.of("KA5678CB", "Skoda Octavia", 2019, 12000, CarStatus.RENTED);

        carRepo.add(car1);
        carRepo.add(car2);
        int initSize = carRepo.size();

        assertTrue(carRepo.removeByIdentity("CE7592BD"));

        int newSize = carRepo.size();

        assertEquals(initSize - 1, newSize);

        assertFalse(carRepo.removeByIdentity("CE7592BD"));
        assertEquals(initSize - 1, carRepo.size());
    }

    @Test 
    @DisplayName("Should throw UnsupportedOperationException")
    void shouldThrowUnsupportedOperationException() {
        GenericRepository<Car> carRepo = new GenericRepository<>("CarRepository", car -> car.getLicensePlate());
        Car car1 = Car.of("CE7592BD", "Toyota Supra", 2020, 35000, CarStatus.AVAILABLE);
        Car car2 = Car.of("KA5678CB", "Skoda Octavia", 2019, 12000, CarStatus.RENTED);

        carRepo.add(car1);
        carRepo.add(car2);

        List<Car> carList = carRepo.findAll();

        assertThrows(UnsupportedOperationException.class, () -> carList.clear());
    }

    @Test 
    @DisplayName("Should work fine with 2 different classes")
    void shouldWorkFine() {
        GenericRepository<Car> carRepo = new GenericRepository<>("CarRepository", car -> car.getLicensePlate());
        GenericRepository<Customer> customerRepo = new GenericRepository<>(
            "CustomerRepository",
            customer -> customer.driverLicense()
        );

        Car car = Car.of("CE7592BD", "Toyota Supra", 2020, 35000, CarStatus.AVAILABLE);
        Customer customer = new Customer("DL987654", "Taras", "Shevchenko", LocalDate.of(1995, 8, 24));
        
        carRepo.add(car);
        customerRepo.add(customer);

        assertEquals(Optional.of(car), carRepo.findByIdentity("CE7592BD"));
        assertEquals(Optional.of(customer), customerRepo.findByIdentity("DL987654"));
    }

    @Test
    @DisplayName("Should throw IllegalArgumentException in add(null)")
    void shouldThrowInNull() {
        GenericRepository<Car> carRepo = new GenericRepository<>("CarRepository", car -> car.getLicensePlate());

        assertThrows(IllegalArgumentException.class, () -> carRepo.add(null));
    }


    private Payment createPayment(
        String paymentId,
        String licensePlate,
        String driverLicense,
        String lastName,
        double amount,
        LocalDate paymentDate,
        PaymentMethod method
    ) {
        Car car = Car.of(licensePlate, "Toyota Corolla", 2021, 30000, CarStatus.AVAILABLE);
        Customer customer = new Customer(driverLicense, "Ivan", lastName, LocalDate.of(1995, 5, 15));
        Branch branch = new Branch("Kyiv-Central", "Kyiv, Vokzalna Square 1");
        Rental rental = Rental.of(car, customer, branch, paymentDate.minusDays(2), paymentDate.plusDays(3));
        return new Payment(paymentId, rental, amount, paymentDate, method);
    }

    @Test
    @DisplayName("Should sort Car objects in natural order using Collections.sort")
    void shouldSortCarsInNaturalOrderWithCollectionsSort() {
        Car carC = Car.of("KA5678CB", "Skoda Octavia", 2019, 120000, CarStatus.RENTED);
        Car carA = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
        Car carB = Car.of("BC9012EX", "Volkswagen Golf", 2022, 28500, CarStatus.MAINTENANCE);

        List<Car> cars = new ArrayList<>(List.of(carC, carA, carB));
        Collections.sort(cars);

        assertEquals(List.of(carA, carB, carC), cars);
    }

    @Test
    @DisplayName("Should sort Payment objects in natural order using Collections.sort")
    void shouldSortPaymentsInNaturalOrderWithCollectionsSort() {
        Payment p3 = createPayment("PAY-003", "AA1234BC", "DL111111", "Shevchenko", 1500.0, LocalDate.of(2026, 5, 10), PaymentMethod.CASH);
        Payment p1 = createPayment("PAY-001", "BC9012EX", "DL222222", "Franko", 1200.0, LocalDate.of(2026, 5, 12), PaymentMethod.CREDIT_CARD);
        Payment p2 = createPayment("PAY-002", "KA5678CB", "DL333333", "Ukrainka", 1800.0, LocalDate.of(2026, 5, 11), PaymentMethod.ONLINE);

        List<Payment> payments = new ArrayList<>(List.of(p3, p1, p2));
        Collections.sort(payments);

        assertEquals(List.of(p1, p2, p3), payments);
    }

    @Test
    @DisplayName("Should order elements with equal first key by second key in multi-level comparator")
    void shouldOrderBySecondKeyWhenFirstKeyIsEqual() {
        CarRepository carRepo = new CarRepository();
        Car car2021HighMileage = Car.of("AX6789KM", "Renault Megane", 2021, 89000, CarStatus.AVAILABLE);
        Car car2021LowMileage = Car.of("CE7592BD", "Toyota Camry", 2021, 18000, CarStatus.AVAILABLE);
        Car car2021MidMileage = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
        Car car2023 = Car.of("BH7890OE", "Hyundai Tucson", 2023, 15200, CarStatus.AVAILABLE);

        carRepo.addAll(List.of(car2021HighMileage, car2021LowMileage, car2021MidMileage, car2023));

        List<Car> sortedCars = carRepo.findAllSortedByYearThenMileage();
        assertEquals(List.of(car2023, car2021LowMileage, car2021MidMileage, car2021HighMileage), sortedCars);

        CarRepository statusRepo = new CarRepository();
        Car avail2020 = Car.of("AA1111AA", "Toyota RAV4", 2020, 40000, CarStatus.AVAILABLE);
        Car avail2023 = Car.of("AA2222AA", "Hyundai Tucson", 2023, 15000, CarStatus.AVAILABLE);
        Car rented2022 = Car.of("BB1111BB", "Skoda Octavia", 2022, 50000, CarStatus.RENTED);
        statusRepo.addAll(List.of(rented2022, avail2020, avail2023));
        assertEquals(List.of(avail2023, avail2020, rented2022), statusRepo.findAllSortedByStatusThenYear());

        PaymentRepository paymentRepo = new PaymentRepository();
        LocalDate sameDate = LocalDate.of(2026, 6, 15);
        Payment pSameDateHigh = createPayment("PAY-001", "AA1234BC", "DL111111", "Shevchenko", 2500.0, sameDate, PaymentMethod.CASH);
        Payment pSameDateLow = createPayment("PAY-002", "BC9012EX", "DL222222", "Franko", 1100.0, sameDate, PaymentMethod.CREDIT_CARD);
        Payment pNewerDate = createPayment("PAY-003", "KA5678CB", "DL333333", "Ukrainka", 3000.0, sameDate.plusDays(5), PaymentMethod.ONLINE);

        paymentRepo.addAll(List.of(pSameDateHigh, pSameDateLow, pNewerDate));

        List<Payment> sortedPayments = paymentRepo.findAllSortedByDateThenAmount();
        assertEquals(List.of(pNewerDate, pSameDateLow, pSameDateHigh), sortedPayments);
    }

    @Test
    @DisplayName("Should return mutually reversed lists for findAllSortedByIdentity in ASC and DESC")
    void shouldReturnMutuallyReversedListsForAscAndDescIdentitySort() {
        CarRepository carRepo = new CarRepository();
        Car car1 = Car.of("KA5678CB", "Skoda Octavia", 2019, 120000, CarStatus.RENTED);
        Car car2 = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
        Car car3 = Car.of("CE7592BD", "Toyota Camry", 2021, 18000, CarStatus.AVAILABLE);
        Car car4 = Car.of("BC9012EX", "Volkswagen Golf", 2022, 28500, CarStatus.MAINTENANCE);
        carRepo.addAll(List.of(car1, car2, car3, car4));

        List<Car> asc = carRepo.findAllSortedByIdentity(SortOrder.ASC);
        List<Car> desc = carRepo.findAllSortedByIdentity(SortOrder.DESC);

        assertEquals(List.of(car2, car4, car3, car1), asc);
        assertEquals(asc, desc.reversed());
        assertEquals(desc, asc.reversed());
    }

    @Test
    @DisplayName("Should sort payments correctly when amount difference is less than one")
    void shouldSortPaymentsWithAmountDifferenceLessThanOne() {
        PaymentRepository paymentRepo = new PaymentRepository();
        Payment pHigh = createPayment("PAY-001", "AA1234BC", "DL111111", "Shevchenko", 100.75, LocalDate.of(2026, 6, 1), PaymentMethod.CASH);
        Payment pLow = createPayment("PAY-002", "BC9012EX", "DL222222", "Franko", 100.20, LocalDate.of(2026, 6, 2), PaymentMethod.CREDIT_CARD);
        Payment pMid = createPayment("PAY-003", "KA5678CB", "DL333333", "Ukrainka", 100.50, LocalDate.of(2026, 6, 3), PaymentMethod.ONLINE);

        paymentRepo.addAll(List.of(pHigh, pLow, pMid));

        List<Payment> sorted = paymentRepo.findAllSortedByAmount();
        assertEquals(List.of(pLow, pMid, pHigh), sorted);
    }

    @Test
    @DisplayName("Should treat distinct objects with equal comparator key as duplicates in TreeSet inconsistent with equals")
    void shouldDropDuplicateInTreeSetWithComparatorInconsistentWithEquals() {
        Car car1 = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
        Car car2 = Car.of("AX6789KM", "Renault Megane", 2021, 89000, CarStatus.AVAILABLE);

        assertFalse(car1.equals(car2));

        Comparator<Car> byYearOnly = Comparator.comparingInt(Car::getYear);
        Set<Car> treeSet = new TreeSet<>(byYearOnly);

        assertTrue(treeSet.add(car1));
        assertFalse(treeSet.add(car2));
        assertEquals(1, treeSet.size());
        assertTrue(treeSet.contains(car2));
    }

    @Test
    @DisplayName("Should find expected cars across model, year range, and two-condition searches")
    void shouldFindCarsMatchingAllCarRepositorySearchMethods() {
        CarRepository carRepo = new CarRepository();
        Car toyota2021 = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
        Car toyota2022 = Car.of("CE7592BD", "Toyota Camry", 2022, 18000, CarStatus.AVAILABLE);
        Car skoda2019 = Car.of("KA5678CB", "Skoda Octavia", 2019, 30000, CarStatus.RENTED);
        Car hyundai2023 = Car.of("BH7890OE", "Hyundai Tucson", 2023, 15200, CarStatus.AVAILABLE);
        Car renault2021HighMileage = Car.of("AX6789KM", "Renault Megane", 2021, 89000, CarStatus.AVAILABLE);

        carRepo.addAll(List.of(toyota2021, toyota2022, skoda2019, hyundai2023, renault2021HighMileage));

        List<Car> toyotas = carRepo.findByModelContaining("  toyota ");
        assertEquals(2, toyotas.size());
        assertTrue(toyotas.containsAll(List.of(toyota2021, toyota2022)));

        List<Car> newestInRange = carRepo.findTopNewestByYearRange(2020, 2022, 2);
        assertEquals(2, newestInRange.size());
        assertEquals(toyota2022, newestInRange.get(0));
        assertFalse(newestInRange.contains(skoda2019));
        assertFalse(newestInRange.contains(hyundai2023));

        List<Car> availableLowMileage = carRepo.findByStatusAndMaxMileage(CarStatus.AVAILABLE, 50000);
        assertEquals(3, availableLowMileage.size());
        assertTrue(availableLowMileage.containsAll(List.of(toyota2021, toyota2022, hyundai2023)));
        assertFalse(availableLowMileage.contains(skoda2019));
        assertFalse(availableLowMileage.contains(renault2021HighMileage));
    }

    @Test
    @DisplayName("Should find expected payments across license, amount range, and two-condition method and date searches")
    void shouldFindPaymentsMatchingAllPaymentRepositorySearchMethods() {
        PaymentRepository paymentRepo = new PaymentRepository();
        LocalDate targetDate = LocalDate.of(2026, 6, 3);
        Payment pBelow = createPayment("PAY-001", "AA1234BC", "DL111111", "Shevchenko", 999.99, targetDate, PaymentMethod.CASH);
        Payment pMinBoundary = createPayment("PAY-002", "BC9012EX", "DL222222", "Franko", 1000.00, LocalDate.of(2026, 6, 2), PaymentMethod.CREDIT_CARD);
        Payment pInside = createPayment("PAY-003", "KA5678CB", "DL111111", "Shevchenko", 1500.50, targetDate, PaymentMethod.CREDIT_CARD);
        Payment pSameRentalSecondPayment = new Payment("PAY-005", pInside.rental(), 500.00, targetDate, PaymentMethod.CREDIT_CARD);
        Payment pAbove = createPayment("PAY-004", "CE7592BD", "DL333333", "Ukrainka", 2000.01, LocalDate.of(2026, 6, 4), PaymentMethod.ONLINE);

        paymentRepo.addAll(List.of(pBelow, pMinBoundary, pInside, pSameRentalSecondPayment, pAbove));

        List<Payment> byLicense = paymentRepo.findByCustomerDrivingLicense(" dl111111 ");
        assertEquals(3, byLicense.size());
        assertTrue(byLicense.containsAll(List.of(pBelow, pInside, pSameRentalSecondPayment)));

        List<Payment> inRange = paymentRepo.findByAmountRange(1000.0, 2000.0);
        assertEquals(2, inRange.size());
        assertTrue(inRange.containsAll(List.of(pMinBoundary, pInside)));
        assertFalse(inRange.contains(pBelow));
        assertFalse(inRange.contains(pAbove));

        List<Rental> creditCardRentalsOnDate = paymentRepo.findRentalsByPaymentMethodAndDate(PaymentMethod.CREDIT_CARD, targetDate);
        assertEquals(1, creditCardRentalsOnDate.size());
        assertEquals(List.of(pInside.rental()), creditCardRentalsOnDate);
        assertFalse(creditCardRentalsOnDate.contains(pBelow.rental()));
        assertFalse(creditCardRentalsOnDate.contains(pMinBoundary.rental()));
    }

    @Test
    @DisplayName("Should return Optional.empty when single-object search finds no match")
    void shouldReturnOptionalEmptyWhenSingleObjectSearchHasNoMatch() {
        CarRepository carRepo = new CarRepository();
        Car rentedSkoda = Car.of("KA5678CB", "Skoda Octavia", 2019, 120000, CarStatus.RENTED);
        Car availableToyota = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
        carRepo.addAll(List.of(rentedSkoda, availableToyota));

        assertEquals(Optional.empty(), carRepo.findFirstAvailableByModel("Lamborghini"));
        assertEquals(Optional.empty(), carRepo.findFirstAvailableByModel("Skoda"));
        assertEquals(Optional.of(availableToyota), carRepo.findFirstAvailableByModel("Toyota"));

        PaymentRepository paymentRepo = new PaymentRepository();
        Payment p1 = createPayment("PAY-001", "AA1234BC", "DL111111", "Shevchenko", 1500.0, LocalDate.of(2026, 6, 1), PaymentMethod.CASH);
        paymentRepo.add(p1);

        assertEquals(Optional.empty(), paymentRepo.findByPaymentId("PAY-999"));
        assertEquals(Optional.of(p1), paymentRepo.findByPaymentId("pay-001"));
    }

    @Test
    @DisplayName("Should group items with expected group count and group sizes using groupingBy")
    void shouldGroupItemsWithExpectedGroupCountAndGroupSize() {
        CarRepository carRepo = new CarRepository();
        carRepo.addAll(List.of(
            Car.of("AA1234BC", "Toyota RAV4", 2021, 40000, CarStatus.AVAILABLE),
            Car.of("CE7592BD", "Toyota Camry", 2022, 20000, CarStatus.AVAILABLE),
            Car.of("BH7890OE", "Hyundai Tucson", 2023, 30000, CarStatus.AVAILABLE),
            Car.of("KA5678CB", "Skoda Octavia", 2019, 120000, CarStatus.RENTED),
            Car.of("AM2345TT", "Ford Focus", 2018, 180000, CarStatus.RENTED),
            Car.of("BC9012EX", "Volkswagen Golf", 2022, 28500, CarStatus.MAINTENANCE)
        ));

        Map<CarStatus, List<Car>> groupedCars = carRepo.groupByStatus();
        assertEquals(3, groupedCars.size());
        assertEquals(3, groupedCars.get(CarStatus.AVAILABLE).size());
        assertEquals(2, groupedCars.get(CarStatus.RENTED).size());
        assertEquals(1, groupedCars.get(CarStatus.MAINTENANCE).size());

        Map<CarStatus, Double> avgMileage = carRepo.averageMileageByStatus();
        assertEquals(30000.0, avgMileage.get(CarStatus.AVAILABLE), 0.001);
        assertEquals(150000.0, avgMileage.get(CarStatus.RENTED), 0.001);

        PaymentRepository paymentRepo = new PaymentRepository();
        paymentRepo.addAll(List.of(
            createPayment("PAY-001", "AA1234BC", "DL111111", "Shevchenko", 1000.0, LocalDate.of(2026, 6, 1), PaymentMethod.CREDIT_CARD),
            createPayment("PAY-002", "BC9012EX", "DL222222", "Franko", 1200.0, LocalDate.of(2026, 6, 2), PaymentMethod.CREDIT_CARD),
            createPayment("PAY-003", "KA5678CB", "DL333333", "Ukrainka", 800.0, LocalDate.of(2026, 6, 3), PaymentMethod.CASH)
        ));

        Map<PaymentMethod, List<Payment>> groupedPayments = paymentRepo.groupByMethod();
        assertEquals(2, groupedPayments.size());
        assertEquals(2, groupedPayments.get(PaymentMethod.CREDIT_CARD).size());
        assertEquals(1, groupedPayments.get(PaymentMethod.CASH).size());

        Map<PaymentMethod, Long> counts = paymentRepo.countByMethod();
        assertEquals(2L, counts.get(PaymentMethod.CREDIT_CARD));
        assertEquals(1L, counts.get(PaymentMethod.CASH));
    }

    @Test
    @DisplayName("Should return meaningful values without throwing when aggregating empty repositories")
    void shouldReturnMeaningfulValuesWhenAggregatingEmptyRepositories() {
        CarRepository emptyCarRepo = new CarRepository();
        assertEquals(0, emptyCarRepo.totalMileage());
        assertTrue(emptyCarRepo.groupByStatus().isEmpty());
        assertTrue(emptyCarRepo.averageMileageByStatus().isEmpty());

        PaymentRepository emptyPaymentRepo = new PaymentRepository();
        assertEquals(0.0, emptyPaymentRepo.totalPaymentAmount(), 0.0001);
        assertTrue(emptyPaymentRepo.groupByMethod().isEmpty());
        assertTrue(emptyPaymentRepo.countByMethod().isEmpty());
    }

    @Test
    @DisplayName("Should throw IllegalStateException when reusing an already consumed stream")
    void shouldThrowIllegalStateExceptionWhenReusingConsumedStream() {
        CarRepository carRepo = new CarRepository();
        carRepo.add(Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE));
        carRepo.add(Car.of("KA5678CB", "Skoda Octavia", 2019, 120000, CarStatus.RENTED));

        Stream<Car> stream = carRepo.stream();
        long count = stream.count();
        assertEquals(2L, count);

        assertThrows(IllegalStateException.class, stream::toList);
    }

    private static Rental createSampleRental(LocalDate startDate, LocalDate endDate) {
        Car car = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
        Customer customer = new Customer("DL987654", "Taras", "Shevchenko", LocalDate.of(1995, 8, 24));
        Branch branch = new Branch("Kyiv-Central", "Kyiv, Vokzalna Square 1");
        return Rental.of(car, customer, branch, startDate, endDate);
    }

    @Test
    @DisplayName("Should save and load an equal list of objects in JSON format")
    void shouldSaveAndLoadEqualListInJson(@TempDir Path tempDir) throws IOException {
        Path jsonFile = tempDir.resolve("cars.json");
        FileStorage<Car> storage = new FileStorage<>(Car.class);
        List<Car> expected = List.of(
            Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE),
            Car.of("KA5678CB", "Skoda Octavia", 2019, 120000, CarStatus.RENTED),
            Car.of("BC9012EX", "Volkswagen Golf", 2022, 28500, CarStatus.MAINTENANCE)
        );

        storage.save(jsonFile, expected);
        List<Car> loaded = storage.load(jsonFile);

        assertEquals(expected, loaded);
        assertEquals(expected.get(1).getModel(), loaded.get(1).getModel());
        assertEquals(expected.get(1).getYear(), loaded.get(1).getYear());
        assertEquals(expected.get(1).getMileage(), loaded.get(1).getMileage());
        assertEquals(expected.get(1).getStatus(), loaded.get(1).getStatus());
    }

    @Test
    @DisplayName("Should save and load an equal list of objects in YAML format")
    void shouldSaveAndLoadEqualListInYaml(@TempDir Path tempDir) throws IOException {
        Path yamlFile = tempDir.resolve("payments.yaml");
        FileStorage<Payment> storage = new FileStorage<>(Payment.class);
        LocalDate baseDate = LocalDate.now().minusDays(10);
        List<Payment> expected = List.of(
            createPayment("PAY-001", "AA1234BC", "DL111111", "Shevchenko", 1250.75, baseDate, PaymentMethod.CREDIT_CARD),
            createPayment("PAY-002", "KA5678CB", "DL222222", "Franko", 1850.50, baseDate.plusDays(1), PaymentMethod.CASH)
        );

        storage.save(yamlFile, expected);
        List<Payment> loaded = storage.load(yamlFile);

        assertEquals(expected, loaded);
    }

    @Test
    @DisplayName("Should write LocalDate fields as ISO strings in saved JSON and YAML files")
    void shouldWriteDatesAsIsoStringsInSavedFiles(@TempDir Path tempDir) throws IOException {
        Path jsonFile = tempDir.resolve("payments.json");
        Path yamlFile = tempDir.resolve("payments.yml");
        FileStorage<Payment> storage = new FileStorage<>(Payment.class);
        LocalDate paymentDate = LocalDate.of(2025, 11, 2);
        Payment payment = createPayment("PAY-ISO", "AA1234BC", "DL111111", "Shevchenko", 1500.0, paymentDate, PaymentMethod.ONLINE);

        storage.save(jsonFile, List.of(payment));
        storage.save(yamlFile, List.of(payment));

        String jsonContent = Files.readString(jsonFile);
        String yamlContent = Files.readString(yamlFile);

        assertTrue(jsonContent.contains("\"2025-11-02\""));
        assertFalse(jsonContent.contains("[ 2025, 11, 2 ]"));
        assertFalse(jsonContent.contains("[2025,11,2]"));

        assertTrue(yamlContent.contains("2025-11-02"));
        assertFalse(yamlContent.contains("- 2025\n"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"data.txt", "data.xml", "data.csv", "noextension"})
    @DisplayName("Should throw IllegalArgumentException for unsupported file extensions")
    void shouldThrowForUnsupportedFileExtension(String fileName, @TempDir Path tempDir) {
        Path unsupportedFile = tempDir.resolve(fileName);
        FileStorage<Car> storage = new FileStorage<>(Car.class);

        assertThrows(IllegalArgumentException.class, () -> DataFormat.fromPath(unsupportedFile));
        assertThrows(IllegalArgumentException.class, () -> storage.load(unsupportedFile));
        assertThrows(IllegalArgumentException.class, () -> storage.save(unsupportedFile, List.of()));
    }

    static Stream<Arguments> invalidCarsForStandardAnnotations() {
        return Stream.of(
            Arguments.of(Car.of("", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE), "licensePlate"),
            Arguments.of(Car.of("   ", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE), "licensePlate"),
            Arguments.of(Car.of("AA1234BC", "", 2021, 45000, CarStatus.AVAILABLE), "model"),
            Arguments.of(Car.of("AA1234BC", "Toyota RAV4", 1899, 45000, CarStatus.AVAILABLE), "year"),
            Arguments.of(Car.of("AA1234BC", "Toyota RAV4", 2027, 45000, CarStatus.AVAILABLE), "year"),
            Arguments.of(Car.of("AA1234BC", "Toyota RAV4", 2021, -1, CarStatus.AVAILABLE), "mileage"),
            Arguments.of(Car.of("AA1234BC", "Toyota RAV4", 2021, 2_000_001, CarStatus.AVAILABLE), "mileage"),
            Arguments.of(Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, null), "status")
        );
    }

    @ParameterizedTest
    @MethodSource("invalidCarsForStandardAnnotations")
    @DisplayName("Should report expected field violation for each standard annotation on Car")
    void shouldCatchInvalidValuesWithStandardAnnotationsOnCar(Car invalidCar, String expectedField) {
        Set<ConstraintViolation<Car>> violations = validator.validate(invalidCar);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals(expectedField)));
    }

    static Stream<Arguments> invalidPaymentsForStandardAnnotations() {
        LocalDate start = LocalDate.now().minusDays(5);
        LocalDate end = LocalDate.now().minusDays(1);
        Rental rental = createSampleRental(start, end);
        return Stream.of(
            Arguments.of(new Payment("", rental, 1000.0, end, PaymentMethod.CASH), "paymentId"),
            Arguments.of(new Payment("PAY-001", null, 1000.0, end, PaymentMethod.CASH), "rental"),
            Arguments.of(new Payment("PAY-001", rental, 0.0, end, PaymentMethod.CASH), "amount"),
            Arguments.of(new Payment("PAY-001", rental, -100.0, end, PaymentMethod.CASH), "amount"),
            Arguments.of(new Payment("PAY-001", rental, 1000.0, null, PaymentMethod.CASH), "paymentDate"),
            Arguments.of(new Payment("PAY-001", rental, 1000.0, LocalDate.now().plusDays(2), PaymentMethod.CASH), "paymentDate"),
            Arguments.of(new Payment("PAY-001", rental, 1000.0, end, null), "paymentMethod")
        );
    }

    @ParameterizedTest
    @MethodSource("invalidPaymentsForStandardAnnotations")
    @DisplayName("Should report expected field violation for each standard annotation on Payment")
    void shouldCatchInvalidValuesWithStandardAnnotationsOnPayment(Payment invalidPayment, String expectedField) {
        Set<ConstraintViolation<Payment>> violations = validator.validate(invalidPayment);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals(expectedField)));
    }

    @Test
    @DisplayName("Should pass custom ValidPaymentDate annotation for valid date and fail when payment is before rental start")
    void shouldValidateCustomValidPaymentDateAnnotation() {
        LocalDate start = LocalDate.now().minusDays(5);
        LocalDate end = LocalDate.now().minusDays(1);
        Rental rental = createSampleRental(start, end);

        Payment validSameDay = new Payment("PAY-OK-1", rental, 1200.0, start, PaymentMethod.CREDIT_CARD);
        Payment validAfterStart = new Payment("PAY-OK-2", rental, 1200.0, end, PaymentMethod.CREDIT_CARD);
        Payment invalidBeforeStart = new Payment("PAY-BAD", rental, 1200.0, start.minusDays(1), PaymentMethod.CREDIT_CARD);

        assertTrue(validator.validate(validSameDay).isEmpty());
        assertTrue(validator.validate(validAfterStart).isEmpty());

        Set<ConstraintViolation<Payment>> violations = validator.validate(invalidBeforeStart);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(
            v -> v.getConstraintDescriptor().getAnnotation().annotationType().equals(ValidPaymentDate.class)
        ));
    }

    @Test
    @DisplayName("Should add only valid records to repository and report all rejected records in LoadResult")
    void shouldLoadOnlyValidRecordsAndReportRejectedCount(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("mixed-cars.json");
        FileStorage<Car> storage = new FileStorage<>(Car.class);
        List<Car> records = List.of(
            Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE),
            Car.of("", "Honda Civic", 1880, -100, null),
            Car.of("KA5678CB", "Skoda Octavia", 2019, 120000, CarStatus.RENTED),
            Car.of("BC2222BB", "Mazda 6", 2019, 75000, null)
        );
        storage.save(file, records);

        CarRepository repo = new CarRepository();
        DataLoader loader = new DataLoader(validator);
        LoadResult result = loader.load(file, Car.class, repo);

        assertEquals(4, result.readCount());
        assertEquals(2, result.addedCount());
        assertEquals(2, result.rejected().size());
        assertEquals(2, repo.size());
        assertTrue(repo.findByIdentity("AA1234BC").isPresent());
        assertTrue(repo.findByIdentity("KA5678CB").isPresent());
        String multiViolationEntry = result.rejected().get(0);
        assertTrue(multiViolationEntry.contains("licensePlate"));
        assertTrue(multiViolationEntry.contains("year"));
        assertTrue(multiViolationEntry.contains("mileage"));
        assertTrue(multiViolationEntry.contains("status"));
    }

    @Test
    @DisplayName("Should place duplicate identity into rejected list instead of throwing an exception")
    void shouldRejectDuplicateIdentityWithoutThrowing(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("duplicates.json");
        FileStorage<Car> storage = new FileStorage<>(Car.class);
        List<Car> records = List.of(
            Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE),
            Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE),
            Car.of("KA5678CB", "Skoda Octavia", 2019, 120000, CarStatus.RENTED)
        );
        storage.save(file, records);

        CarRepository repo = new CarRepository();
        DataLoader loader = new DataLoader(validator);
        LoadResult result = assertDoesNotThrow(() -> loader.load(file, Car.class, repo));

        assertEquals(3, result.readCount());
        assertEquals(2, result.addedCount());
        assertEquals(1, result.rejected().size());
        assertEquals(2, repo.size());
        assertTrue(result.rejected().get(0).contains("#2"));
    }

    @Test
    @DisplayName("Should not crash on syntactically broken or missing files and continue loading valid files")
    void shouldHandleBrokenAndMissingFilesWithoutCrashing(@TempDir Path tempDir) throws IOException {
        Path brokenFile = tempDir.resolve("broken.json");
        Files.writeString(brokenFile, "[ { \"licensePlate\": \"AA1234BC\" } { \"licensePlate\": \"KA5678CB\" } ]");
        Path missingFile = tempDir.resolve("does-not-exist.json");
        Path validFile = tempDir.resolve("valid.json");
        new FileStorage<>(Car.class).save(validFile, List.of(
            Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE)
        ));

        CarRepository repo = new CarRepository();
        DataLoader loader = new DataLoader(validator);

        LoadResult brokenResult = assertDoesNotThrow(() -> loader.load(brokenFile, Car.class, repo));
        assertEquals(0, brokenResult.readCount());
        assertEquals(0, brokenResult.addedCount());
        assertEquals(1, brokenResult.rejected().size());

        LoadResult missingResult = assertDoesNotThrow(() -> loader.load(missingFile, Car.class, repo));
        assertEquals(0, missingResult.readCount());
        assertEquals(0, missingResult.addedCount());
        assertEquals(1, missingResult.rejected().size());

        LoadResult validResult = loader.load(validFile, Car.class, repo);
        assertEquals(1, validResult.readCount());
        assertEquals(1, validResult.addedCount());
        assertTrue(validResult.rejected().isEmpty());
        assertEquals(1, repo.size());
    }

    @Test
    @DisplayName("Should throw an exception containing the key name when a required property is missing")
    void shouldThrowExceptionWithKeyNameWhenPropertyIsMissing() {
        Properties props = new Properties();
        props.setProperty("data.blank", "   ");

        IllegalArgumentException missingEx = assertThrows(
            IllegalArgumentException.class,
            () -> Main.getRequiredPath(props, "data.missing.key")
        );
        assertTrue(missingEx.getMessage().contains("data.missing.key"));

        IllegalArgumentException blankEx = assertThrows(
            IllegalArgumentException.class,
            () -> Main.getRequiredPath(props, "data.blank")
        );
        assertTrue(blankEx.getMessage().contains("data.blank"));
    }

    @Test
    @DisplayName("Should successfully parse configured cars JSON file from app.properties with valid and rejected records")
    void shouldLoadConfiguredCarsFileFromAppProperties() throws IOException {
        Properties config = Main.loadConfig();
        Path carsPath = Main.getRequiredPath(config, "data.cars");
        CarRepository repo = new CarRepository();
        DataLoader loader = new DataLoader(validator);

        LoadResult result = loader.load(carsPath, Car.class, repo);

        assertTrue(result.readCount() >= 15, "Expected at least 15 records read, got: " + result.readCount());
        assertTrue(result.addedCount() > 0, "Expected valid cars to be added, rejected: " + result.rejected());
        assertTrue(result.rejected().size() >= 4, "Expected at least 3 invalid records plus 1 duplicate");
    }

    @Test
    @DisplayName("Should successfully parse configured payments YAML file from app.properties with valid and rejected records")
    void shouldLoadConfiguredPaymentsFileFromAppProperties() throws IOException {
        Properties config = Main.loadConfig();
        Path paymentsPath = Main.getRequiredPath(config, "data.payment");
        PaymentRepository repo = new PaymentRepository();
        DataLoader loader = new DataLoader(validator);

        LoadResult result = loader.load(paymentsPath, Payment.class, repo);

        assertTrue(result.readCount() >= 15, "Expected at least 15 records read, got: " + result.readCount());
        assertTrue(result.addedCount() > 0, "Expected valid payments to be added");
        assertTrue(result.rejected().size() >= 4, "Expected at least 3 invalid records plus 1 duplicate");
    }

    @Test
    @DisplayName("Should return an unmodifiable rejected list from LoadResult")
    void shouldReturnUnmodifiableRejectedListFromLoadResult(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("invalid.json");
        new FileStorage<>(Car.class).save(file, List.of(
            Car.of("", "Honda Civic", 2020, 40000, CarStatus.AVAILABLE)
        ));

        CarRepository repo = new CarRepository();
        DataLoader loader = new DataLoader(validator);
        LoadResult result = loader.load(file, Car.class, repo);

        assertThrows(UnsupportedOperationException.class, () -> result.rejected().clear());

        List<String> source = new ArrayList<>(List.of("entry-1"));
        LoadResult direct = new LoadResult(1, 0, source);
        source.add("entry-2");
        assertEquals(1, direct.rejected().size());
    }

    @Test
    @DisplayName("Should handle null licensePlate safely in Car equals and compareTo")
    void shouldHandleNullLicensePlateSafelyInCarEqualsAndCompareTo() {
        Car nullPlateCar = Car.of(null, "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
        Car validCar = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);

        assertFalse(assertDoesNotThrow(() -> nullPlateCar.equals(validCar)));
        assertDoesNotThrow(() -> nullPlateCar.compareTo(validCar));
    }

    @Test
    @DisplayName("Should not apply NotNull annotation to primitive fields in Car")
    void shouldNotApplyNotNullToPrimitiveFieldsInCar() {
        for (Field field : Car.class.getDeclaredFields()) {
            if (field.getType().isPrimitive()) {
                assertFalse(
                    field.isAnnotationPresent(NotNull.class),
                    "Primitive field '" + field.getName() + "' should not be annotated with @NotNull"
                );
            }
        }
    }

    @Test
    @DisplayName("Should parse valid server port and throw containing key name when port property is missing or invalid")
    void shouldParseValidPortAndThrowForMissingOrInvalidPortProperty() {
        Properties props = new Properties();
        props.setProperty("server.port", "8080");
        props.setProperty("server.port.zero", "0");
        props.setProperty("server.port.blank", "   ");
        props.setProperty("server.port.nan", "abc");
        props.setProperty("server.port.high", "70000");

        assertEquals(8080, Main.getRequiredPort(props, "server.port"));
        assertEquals(0, Main.getRequiredPort(props, "server.port.zero"));

        IllegalArgumentException missingEx = assertThrows(
            IllegalArgumentException.class,
            () -> Main.getRequiredPort(props, "server.port.missing")
        );
        assertTrue(missingEx.getMessage().contains("server.port.missing"));

        IllegalArgumentException blankEx = assertThrows(
            IllegalArgumentException.class,
            () -> Main.getRequiredPort(props, "server.port.blank")
        );
        assertTrue(blankEx.getMessage().contains("server.port.blank"));

        IllegalArgumentException nanEx = assertThrows(
            IllegalArgumentException.class,
            () -> Main.getRequiredPort(props, "server.port.nan")
        );
        assertTrue(nanEx.getMessage().contains("server.port.nan"));

        IllegalArgumentException highEx = assertThrows(
            IllegalArgumentException.class,
            () -> Main.getRequiredPort(props, "server.port.high")
        );
        assertTrue(highEx.getMessage().contains("server.port.high"));
    }

    @Test
    @DisplayName("Should validate null arguments safely in GenericRepository replace, identityOf, findByIdentity, and removeByIdentity")
    void shouldValidateNullArgumentsSafelyInGenericRepository() {
        CarRepository repo = new CarRepository();
        Car carWithNullPlate = Car.of(null, "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);

        assertThrows(IllegalArgumentException.class, () -> repo.replace(null));
        assertThrows(IllegalArgumentException.class, () -> repo.replace(carWithNullPlate));
        assertThrows(IllegalArgumentException.class, () -> repo.identityOf(null));
        assertEquals(Optional.empty(), assertDoesNotThrow(() -> repo.findByIdentity(null)));
        assertFalse(assertDoesNotThrow(() -> repo.removeByIdentity(null)));
    }

    @Nested
    @DisplayName("Lab 7 HTTP REST API tests")
    class ApiTests {
        private final ObjectMapper mapper = ObjectMapperFactory.createJsonMapper();
        private CarRepository carRepository;
        private PaymentRepository paymentRepository;
        private ApiServer apiServer;
        private HttpClient httpClient;
        private String baseUrl;

        @BeforeEach
        void setUpServer() throws Exception {
            carRepository = new CarRepository();
            carRepository.addAll(List.of(
                Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE),
                Car.of("KA5678CB", "Skoda Octavia", 2019, 120000, CarStatus.RENTED),
                Car.of("BC9012EX", "Volkswagen Golf", 2022, 28500, CarStatus.MAINTENANCE),
                Car.of("BH7890OE", "Hyundai Tucson", 2023, 15200, CarStatus.AVAILABLE),
                Car.of("AX6789KM", "Renault Megane", 2020, 89000, CarStatus.RESERVED)
            ));

            paymentRepository = new PaymentRepository();
            LocalDate baseDate = LocalDate.now().minusDays(10);
            paymentRepository.addAll(List.of(
                createPayment("PAY-001", "AA1234BC", "DL111111", "Shevchenko", 1250.75, baseDate, PaymentMethod.CREDIT_CARD),
                createPayment("PAY-002", "KA5678CB", "DL222222", "Franko", 1850.50, baseDate.plusDays(1), PaymentMethod.CASH),
                createPayment("PAY-003", "BC9012EX", "DL111111", "Shevchenko", 980.00, baseDate.plusDays(2), PaymentMethod.ONLINE)
            ));

            apiServer = new ApiServer(0, carRepository, paymentRepository);
            apiServer.start();
            httpClient = HttpClient.newHttpClient();
            baseUrl = "http://localhost:" + apiServer.port();
        }

        @AfterEach
        void tearDownServer() throws Exception {
            if (apiServer != null) {
                apiServer.stop();
            }
        }

        private HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }

        private HttpRequest.Builder request(String path) {
            return HttpRequest.newBuilder(URI.create(baseUrl + path));
        }

        @Test
        @DisplayName("GET /api/cars should return 200, expected array length, and JSON UTF-8 Content-Type")
        void shouldGetCarCollectionWithExpectedSizeAndJsonUtf8ContentType() throws Exception {
            HttpResponse<String> response = send(request("/api/cars").GET().build());

            assertEquals(200, response.statusCode());
            String contentType = response.headers().firstValue("Content-Type").orElse("");
            assertTrue(contentType.toLowerCase().contains("application/json"), "Unexpected Content-Type: " + contentType);
            assertTrue(contentType.toLowerCase().contains("charset=utf-8"), "Expected UTF-8 charset in Content-Type: " + contentType);

            List<Car> cars = mapper.readValue(response.body(), new TypeReference<List<Car>>() {});
            assertEquals(5, cars.size());
        }

        @Test
        @DisplayName("GET /api/cars/{id} should return 200 for existing car and 404 ApiError for missing car")
        void shouldGetCarByIdentityAndReturnApiError404WhenMissing() throws Exception {
            HttpResponse<String> existingResp = send(request("/api/cars/AA1234BC").GET().build());
            assertEquals(200, existingResp.statusCode());
            Car car = mapper.readValue(existingResp.body(), Car.class);
            assertEquals("AA1234BC", car.getLicensePlate());
            assertEquals("Toyota RAV4", car.getModel());

            HttpResponse<String> missingResp = send(request("/api/cars/DOES-NOT-EXIST").GET().build());
            assertEquals(404, missingResp.statusCode());
            ApiError error = mapper.readValue(missingResp.body(), ApiError.class);
            assertEquals(404, error.status());
            assertEquals("Not Found", error.error());
            assertEquals("/api/cars/DOES-NOT-EXIST", error.path());
            assertTrue(error.violations().isEmpty());
        }

        @Test
        @DisplayName("POST /api/cars with valid body should return 201 with Location and GET at Location should return same object")
        void shouldPostValidCarReturn201WithLocationAndGetSameObject() throws Exception {
            Car newCar = Car.of("KI7777EX", "Honda Accord", 2024, 5200, CarStatus.AVAILABLE);
            String payload = mapper.writeValueAsString(newCar);

            HttpResponse<String> postResp = send(
                request("/api/cars")
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build()
            );

            assertEquals(201, postResp.statusCode());
            String location = postResp.headers().firstValue("Location").orElse("");
            assertEquals("/api/cars/KI7777EX", location);

            HttpResponse<String> getResp = send(request(location).GET().build());
            assertEquals(200, getResp.statusCode());
            Car fetched = mapper.readValue(getResp.body(), Car.class);
            assertEquals(newCar, fetched);
            assertEquals("Honda Accord", fetched.getModel());
            assertEquals(2024, fetched.getYear());
            assertEquals(5200, fetched.getMileage());
            assertEquals(CarStatus.AVAILABLE, fetched.getStatus());
        }

        @Test
        @DisplayName("POST /api/payments with invalid body should return 400 with expected violations including custom ValidPaymentDate")
        void shouldRejectInvalidPaymentWith400AndCustomAnnotationViolation() throws Exception {
            int initialSize = paymentRepository.size();
            LocalDate start = LocalDate.now().minusDays(5);
            LocalDate end = LocalDate.now().minusDays(1);
            Rental rental = createSampleRental(start, end);
            Payment invalidPayment = new Payment("PAY-BAD", rental, -150.0, start.minusDays(2), null);
            String payload = mapper.writeValueAsString(invalidPayment);

            HttpResponse<String> response = send(
                request("/api/payments")
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build()
            );

            assertEquals(400, response.statusCode());
            ApiError error = mapper.readValue(response.body(), ApiError.class);
            assertEquals(400, error.status());
            assertEquals("Bad Request", error.error());
            assertEquals("/api/payments", error.path());
            assertEquals(3, error.violations().size());
            assertTrue(error.violations().stream().anyMatch(v -> v.field().equals("amount")));
            assertTrue(error.violations().stream().anyMatch(v -> v.field().equals("paymentMethod")));
            assertTrue(error.violations().stream().anyMatch(v ->
                v.field().equals("object") && v.message().contains("раніше дати початку оренди")
            ));
            assertEquals(initialSize, paymentRepository.size());
        }

        @Test
        @DisplayName("POST /api/cars with duplicate identity should return 409 and keep repository size unchanged")
        void shouldRejectDuplicateCarWith409AndKeepRepositorySizeUnchanged() throws Exception {
            int initialSize = carRepository.size();
            Car duplicate = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
            String payload = mapper.writeValueAsString(duplicate);

            HttpResponse<String> response = send(
                request("/api/cars")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build()
            );

            assertEquals(409, response.statusCode());
            ApiError error = mapper.readValue(response.body(), ApiError.class);
            assertEquals(409, error.status());
            assertEquals("Conflict", error.error());
            assertTrue(error.violations().isEmpty());
            assertEquals(initialSize, carRepository.size());
        }

        @Test
        @DisplayName("POST /api/cars with syntactically broken JSON should return 400 and not 500")
        void shouldReturn400ForSyntacticallyBrokenJson() throws Exception {
            HttpResponse<String> response = send(
                request("/api/cars")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{ \"licensePlate\": \"AA1111AA\", ", StandardCharsets.UTF_8))
                    .build()
            );

            assertEquals(400, response.statusCode());
            ApiError error = mapper.readValue(response.body(), ApiError.class);
            assertEquals(400, error.status());
            assertEquals("Bad Request", error.error());
            assertTrue(error.violations().isEmpty());
        }

        @Test
        @DisplayName("POST /api/cars with Content-Type text/plain should return 415")
        void shouldReturn415ForTextPlainContentType() throws Exception {
            HttpResponse<String> response = send(
                request("/api/cars")
                    .header("Content-Type", "text/plain")
                    .POST(HttpRequest.BodyPublishers.ofString("plain text body", StandardCharsets.UTF_8))
                    .build()
            );

            assertEquals(415, response.statusCode());
            ApiError error = mapper.readValue(response.body(), ApiError.class);
            assertEquals(415, error.status());
            assertEquals("Unsupported Media Type", error.error());
            assertTrue(error.violations().isEmpty());
        }

        @Test
        @DisplayName("PUT /api/cars/{id} should return 200 on update, 404 when missing, and 400 on identity mismatch")
        void shouldHandlePutForExistingMissingAndMismatchedIdentity() throws Exception {
            Car updated = Car.of("AA1234BC", "Toyota RAV4 Hybrid", 2021, 51000, CarStatus.RENTED);
            HttpResponse<String> updateResp = send(
                request("/api/cars/AA1234BC")
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(updated), StandardCharsets.UTF_8))
                    .build()
            );
            assertEquals(200, updateResp.statusCode());

            HttpResponse<String> getResp = send(request("/api/cars/AA1234BC").GET().build());
            assertEquals(200, getResp.statusCode());
            Car fetched = mapper.readValue(getResp.body(), Car.class);
            assertEquals("Toyota RAV4 Hybrid", fetched.getModel());
            assertEquals(51000, fetched.getMileage());
            assertEquals(CarStatus.RENTED, fetched.getStatus());

            Car missing = Car.of("ZZ9999ZZ", "Audi Q7", 2023, 10000, CarStatus.AVAILABLE);
            HttpResponse<String> missingResp = send(
                request("/api/cars/ZZ9999ZZ")
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(missing), StandardCharsets.UTF_8))
                    .build()
            );
            assertEquals(404, missingResp.statusCode());
            ApiError missingError = mapper.readValue(missingResp.body(), ApiError.class);
            assertEquals(404, missingError.status());
            assertEquals("Not Found", missingError.error());

            Car mismatched = Car.of("KA5678CB", "Skoda Octavia", 2019, 125000, CarStatus.RENTED);
            HttpResponse<String> mismatchResp = send(
                request("/api/cars/AA1234BC")
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(mismatched), StandardCharsets.UTF_8))
                    .build()
            );
            assertEquals(400, mismatchResp.statusCode());
            ApiError mismatchError = mapper.readValue(mismatchResp.body(), ApiError.class);
            assertEquals(400, mismatchError.status());
            assertEquals("Bad Request", mismatchError.error());
        }

        @Test
        @DisplayName("DELETE /api/cars/{id} should return 204 and subsequent GET should return 404")
        void shouldDeleteCarWith204AndReturn404OnSubsequentGet() throws Exception {
            HttpResponse<String> deleteResp = send(request("/api/cars/AA1234BC").DELETE().build());
            assertEquals(204, deleteResp.statusCode());
            assertTrue(deleteResp.body().isEmpty());

            HttpResponse<String> getResp = send(request("/api/cars/AA1234BC").GET().build());
            assertEquals(404, getResp.statusCode());
            ApiError error = mapper.readValue(getResp.body(), ApiError.class);
            assertEquals(404, error.status());
            assertEquals("Not Found", error.error());
        }

        @Test
        @DisplayName("Unsupported HTTP methods should return 405 in ApiError format")
        void shouldReturn405ApiErrorForUnsupportedMethods() throws Exception {
            HttpResponse<String> deleteCollectionResp = send(request("/api/cars").DELETE().build());
            assertEquals(405, deleteCollectionResp.statusCode());
            ApiError deleteError = mapper.readValue(deleteCollectionResp.body(), ApiError.class);
            assertEquals(405, deleteError.status());
            assertEquals("Method Not Allowed", deleteError.error());
            assertTrue(deleteError.violations().isEmpty());

            HttpResponse<String> patchItemResp = send(
                request("/api/cars/AA1234BC")
                    .header("Content-Type", "application/json")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString("{}", StandardCharsets.UTF_8))
                    .build()
            );
            assertEquals(405, patchItemResp.statusCode());
            ApiError patchError = mapper.readValue(patchItemResp.body(), ApiError.class);
            assertEquals(405, patchError.status());
            assertEquals("Method Not Allowed", patchError.error());
        }

        @Test
        @DisplayName("Sorting with order=ASC and order=DESC should return mutually reversed lists and unknown sort should return 400")
        void shouldSortAscAndDescAsMutuallyReversedAndReturn400ForUnknownSort() throws Exception {
            HttpResponse<String> ascResp = send(request("/api/cars?sort=mileage&order=ASC").GET().build());
            HttpResponse<String> descResp = send(request("/api/cars?sort=mileage&order=DESC").GET().build());

            assertEquals(200, ascResp.statusCode());
            assertEquals(200, descResp.statusCode());

            List<Car> asc = mapper.readValue(ascResp.body(), new TypeReference<List<Car>>() {});
            List<Car> desc = mapper.readValue(descResp.body(), new TypeReference<List<Car>>() {});
            assertEquals(5, asc.size());
            assertEquals(asc, desc.reversed());
            assertEquals(desc, asc.reversed());

            HttpResponse<String> invalidSortResp = send(request("/api/cars?sort=nonExistentField").GET().build());
            assertEquals(400, invalidSortResp.statusCode());
            ApiError error = mapper.readValue(invalidSortResp.body(), ApiError.class);
            assertEquals(400, error.status());
            assertEquals("Bad Request", error.error());
        }

        @Test
        @DisplayName("Range filtering and pagination should return expected subset and reject invalid parameters with 400")
        void shouldFilterByRangeAndPaginateToExpectedSubset() throws Exception {
            HttpResponse<String> response = send(
                request("/api/cars?minYear=2020&maxYear=2022&sort=year&order=DESC&limit=2&offset=1").GET().build()
            );
            assertEquals(200, response.statusCode());

            List<Car> subset = mapper.readValue(response.body(), new TypeReference<List<Car>>() {});
            assertEquals(2, subset.size());
            assertEquals("AA1234BC", subset.get(0).getLicensePlate());
            assertEquals("AX6789KM", subset.get(1).getLicensePlate());

            HttpResponse<String> badLimitResp = send(request("/api/cars?limit=-5").GET().build());
            assertEquals(400, badLimitResp.statusCode());
        }

        @Test
        @DisplayName("Object with Ukrainian text and spaces in identity should round-trip unchanged via POST and GET")
        void shouldPreserveUkrainianTextAcrossPostAndGet() throws Exception {
            Car ukrainianCar = Car.of("АА 9988 КТ", "Шкода Октавія Турбо — Київ", 2023, 12500, CarStatus.AVAILABLE);
            String payload = mapper.writeValueAsString(ukrainianCar);

            HttpResponse<String> postResp = send(
                request("/api/cars")
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build()
            );
            assertEquals(201, postResp.statusCode());
            String location = postResp.headers().firstValue("Location").orElse("");
            assertFalse(location.isBlank());

            HttpResponse<String> getResp = send(request(location).GET().build());
            assertEquals(200, getResp.statusCode());
            Car fetched = mapper.readValue(getResp.body(), Car.class);
            assertEquals("АА 9988 КТ", fetched.getLicensePlate());
            assertEquals("Шкода Октавія Турбо — Київ", fetched.getModel());
        }

        @Test
        @DisplayName("Concurrent POST requests with the same identity should produce exactly one 201 and remaining 409")
        void shouldAllowOnlyOne201AndReturn409ForConcurrentDuplicatePosts() throws Exception {
            int requestCount = 8;
            int initialSize = carRepository.size();
            Car concurrentCar = Car.of("CC1122DD", "Mazda CX-5", 2024, 1500, CarStatus.AVAILABLE);
            String payload = mapper.writeValueAsString(concurrentCar);

            CountDownLatch startGate = new CountDownLatch(1);
            List<CompletableFuture<HttpResponse<String>>> futures = new ArrayList<>();

            for (int i = 0; i < requestCount; i++) {
                HttpRequest req = request("/api/cars")
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build();

                CompletableFuture<HttpResponse<String>> future = CompletableFuture.supplyAsync(() -> {
                    try {
                        startGate.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    }
                    return null;
                }).thenCompose(ignored -> httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)));

                futures.add(future);
            }

            startGate.countDown();
            List<Integer> statuses = futures.stream().map(CompletableFuture::join).map(HttpResponse::statusCode).toList();

            long createdCount = statuses.stream().filter(code -> code == 201).count();
            long conflictCount = statuses.stream().filter(code -> code == 409).count();

            assertEquals(1, createdCount, "Expected exactly one 201 Created, got statuses: " + statuses);
            assertEquals(requestCount - 1, conflictCount, "Expected all other requests to get 409 Conflict, got statuses: " + statuses);
            assertEquals(initialSize + 1, carRepository.size());
            assertTrue(carRepository.findByIdentity("CC1122DD").isPresent());
        }

        @Test
        @DisplayName("GET /api/cars/stats and unknown endpoints should return 200 CarStats and 404 ApiError respectively")
        void shouldReturnCarStatsAnd404ApiErrorForUnknownPath() throws Exception {
            HttpResponse<String> statsResp = send(request("/api/cars/stats").GET().build());
            assertEquals(200, statsResp.statusCode());
            CarStats stats = mapper.readValue(statsResp.body(), CarStats.class);
            assertEquals(5, stats.size());
            assertEquals(45000 + 120000 + 28500 + 15200 + 89000, stats.totalMileage());

            HttpResponse<String> unknownResp = send(request("/api/unknown").GET().build());
            assertEquals(404, unknownResp.statusCode());
            ApiError unknownError = mapper.readValue(unknownResp.body(), ApiError.class);
            assertEquals(404, unknownError.status());
            assertEquals("Not Found", unknownError.error());

            HttpResponse<String> extraSegmentResp = send(request("/api/cars/AA1234BC/extra").GET().build());
            assertEquals(404, extraSegmentResp.statusCode());
        }

        // --- Bug-uncovering tests ---

        @Test
        @DisplayName("GET /api/payments and /api/payments/stats should be mapped and return 200")
        void shouldServePaymentsCollectionAndStatsEndpoints() throws Exception {
            HttpResponse<String> listResp = send(request("/api/payments").GET().build());
            assertEquals(200, listResp.statusCode(), "Expected /api/payments to be mapped with leading slash in ApiServer");
            List<Payment> payments = mapper.readValue(listResp.body(), new TypeReference<List<Payment>>() {});
            assertEquals(3, payments.size());

            HttpResponse<String> statsResp = send(request("/api/payments/stats").GET().build());
            assertEquals(200, statsResp.statusCode());
            PaymentStats stats = mapper.readValue(statsResp.body(), PaymentStats.class);
            assertEquals(3, stats.size());
        }

        @Test
        @DisplayName("Sorting by field with tied values in ASC and DESC should still return strictly reversed lists")
        void shouldReturnMutuallyReversedListsWhenSortFieldHasTies() throws Exception {
            carRepository.add(Car.of("AA9999ZZ", "Honda Civic", 2021, 30000, CarStatus.AVAILABLE));
            paymentRepository.add(createPayment("PAY-004", "BH7890OE", "DL333333", "Ukrainka", 1250.75, LocalDate.now().minusDays(3), PaymentMethod.CASH));

            HttpResponse<String> ascResp = send(request("/api/cars?sort=year&order=ASC").GET().build());
            HttpResponse<String> descResp = send(request("/api/cars?sort=year&order=DESC").GET().build());
            HttpResponse<String> ascPayResp = send(request("/api/payments?sort=amount&order=ASC").GET().build());
            HttpResponse<String> descPayResp = send(request("/api/payments?sort=amount&order=DESC").GET().build());

            assertEquals(200, ascResp.statusCode());
            assertEquals(200, descResp.statusCode());
            assertEquals(200, ascPayResp.statusCode());
            assertEquals(200, descPayResp.statusCode());

            List<Car> asc = mapper.readValue(ascResp.body(), new TypeReference<List<Car>>() {});
            List<Car> desc = mapper.readValue(descResp.body(), new TypeReference<List<Car>>() {});
            List<Payment> ascPay = mapper.readValue(ascPayResp.body(), new TypeReference<List<Payment>>() {});
            List<Payment> descPay = mapper.readValue(descPayResp.body(), new TypeReference<List<Payment>>() {});
            assertEquals(asc, desc.reversed(), "ASC and DESC must be mutually reversed even when multiple cars share the same year");
            assertEquals(ascPay, descPay.reversed(), "ASC and DESC must be mutually reversed even when multiple payments share the same amount");
        }

        @Test
        @DisplayName("DELETE and PUT on read-only endpoints should return 405 Method Not Allowed")
        void shouldReturn405ForDeleteAndPutOnStatsEndpoint() throws Exception {
            HttpResponse<String> deleteStatsResp = send(request("/api/cars/stats").DELETE().build());
            assertEquals(405, deleteStatsResp.statusCode(), "DELETE /api/cars/stats should return 405 instead of 404");
            HttpResponse<String> deleteStatsResp2 = send(request("/api/payments/stats").DELETE().build());
            assertEquals(405, deleteStatsResp2.statusCode(), "DELETE /api/payments/stats should return 405 instead of 404");

            Car car = Car.of("AA1234BC", "Toyota RAV4", 2021, 45000, CarStatus.AVAILABLE);
            HttpResponse<String> putStatsResp = send(
                request("/api/cars/stats")
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(car), StandardCharsets.UTF_8))
                    .build()
            );
            assertEquals(405, putStatsResp.statusCode(), "PUT /api/cars/stats should return 405 instead of 400");

            Customer customer = new Customer("DL987654", "Taras", "Shevchenko", LocalDate.of(1995, 8, 24));
            Branch branch = new Branch("Kyiv-Central", "Kyiv, Vokzalna Square 1");
            Rental rental = Rental.of(car, customer, branch, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 5));
            Payment payment = new Payment("PAY-01", rental, 1250.75, LocalDate.of(2026, 5, 5), PaymentMethod.CREDIT_CARD);
            HttpResponse<String> putStatsResp2 = send(
                request("/api/payments/stats")
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payment), StandardCharsets.UTF_8))
                    .build()
            );
            assertEquals(405, putStatsResp2.statusCode(), "PUT /api/payments/stats should return 405 instead of 400");
        }

        @Test
        @DisplayName("POST /api/payments should reject payment whose nested rental car fails validation")
        void shouldRejectPaymentWithInvalidNestedCarDuringPostValidation() throws Exception {
            int initialSize = paymentRepository.size();
            LocalDate start = LocalDate.now().minusDays(5);
            LocalDate end = LocalDate.now().minusDays(1);
            Car invalidNestedCar = Car.of("AA1234BC", "Broken Car", 1800, -500, CarStatus.AVAILABLE);
            Customer customer = new Customer("DL987654", "Taras", "Shevchenko", LocalDate.of(1995, 8, 24));
            Branch branch = new Branch("Kyiv-Central", "Kyiv, Vokzalna Square 1");
            Rental rentalWithInvalidCar = Rental.of(invalidNestedCar, customer, branch, start, end);
            Payment payment = new Payment("PAY-NESTED-BAD", rentalWithInvalidCar, 1200.0, end, PaymentMethod.CASH);

            HttpResponse<String> response = send(
                request("/api/payments")
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payment), StandardCharsets.UTF_8))
                    .build()
            );

            assertEquals(400, response.statusCode(), "Nested Car violations should be validated via @Valid on Payment.rental and Rental.car");
            assertEquals(initialSize, paymentRepository.size());
        }

        @Test
        @DisplayName("GET with blank order parameter should return 400 instead of silently defaulting to ASC")
        void shouldReturn400WhenOrderQueryParameterIsBlank() throws Exception {
            HttpResponse<String> response = send(request("/api/cars?order=").GET().build());
            HttpResponse<String> response2 = send(request("/api/payments?order=").GET().build());
            assertEquals(400, response.statusCode(), "Blank order parameter should be rejected with 400 rather than silently ignored");
            assertEquals(400, response2.statusCode(), "Blank order parameter should be rejected with 400 rather than silently ignored");
        }
    }
}
