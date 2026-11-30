package ua.rental.repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ua.rental.model.Car;
import ua.rental.model.CarStatus;
import ua.rental.util.RentalUtils;

public class CarRepository extends GenericRepository<Car> {
    private static final Logger log = LoggerFactory.getLogger(CarRepository.class);

    public CarRepository() {
        super("cars", Car::getLicensePlate);
    }

    public List<Car> findAllSortedByYearThenMileage() {
        List<Car> result = findAllSorted(Comparator.comparingInt(Car::getYear).reversed().thenComparingInt(Car::getMileage));
        if (result.isEmpty()) {
            log.warn("Sorted cars by year DESC then mileage ASC, returned 0 elements");
        } else {
            log.info("Sorted cars by year DESC then mileage ASC, returned {} elements", result.size());
        }
        return result;
    }

    public List<Car> findAllSortedByModel() {
        List<Car> result = findAllSorted(Comparator.comparing(Car::getModel, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        if (result.isEmpty()) {
            log.warn("Sorted cars by model ASC (case-insensitive, nulls last), returned 0 elements");
        } else {
            log.info("Sorted cars by model ASC (case-insensitive, nulls last), returned {} elements", result.size());
        }
        return result;
    }

    public List<Car> findAllSortedByStatusThenYear() {
        List<Car> result = findAllSorted(Comparator.comparing(Car::getStatus).thenComparing(Comparator.comparingInt(Car::getYear).reversed()));
        if (result.isEmpty()) {
            log.warn("Sorted cars by status then year, returned 0 elements");
        } else {
            log.info("Sorted cars by status then year, returned {} elements", result.size());
        }
        return result;
    }

    public List<Car> findByModelContaining(String query) {
        if (query == null || query.isBlank()) {
            log.error("Search query for model containing cannot be null or blank");
        }
        RentalUtils.requireNotEmpty(query, "query");
        List<Car> result = this.stream().filter(c -> c.getModel().toLowerCase().contains(query.strip().toLowerCase())).toList();
        if (result.isEmpty()) {
            log.warn("Search by model containing '{}' returned 0 cars", query);
        } else {
            log.info("Search by model containing '{}' found {} cars", query, result.size());
        }
        return result;
    }

    public List<Car> findTopNewestByYearRange(int from, int to, int limit) {
        if (limit < 0) {
            log.error("Invalid negative limit {} for year range search [{}..{}]", limit, from, to);
        }
        RentalUtils.requirePositive(limit, "limit");
        if(from > to) {
            log.error("Invalid range; from is greater than to ([{}..{}])", from, to);
            throw new IllegalArgumentException("Start of range should be less than end, got: [" + from + ".." + to + "]");
        }
        Comparator<Car> byYear = Comparator.comparing(Car::getYear);
        List<Car> result = this.stream().filter(c -> c.getYear() >= from && c.getYear() <= to)
                            .sorted(byYear.reversed())
                            .limit(limit).toList();
        if (result.isEmpty()) {
            log.warn("Search by year range [{}..{}] with limit {} returned 0 cars", from, to, limit);
        } else {
            log.info("Search by year range [{}..{}] with limit {} found {} cars", from, to, limit, result.size());
        }
        return result;
    }

    public List<Car> findByStatusAndMaxMileage(CarStatus status, int maxMileage) {
        if (status == null) {
            log.error("Invalid value: status is null");
        }
        RentalUtils.requireNotNull(status, "status");
        if (maxMileage < 0) {
            log.error("Invalid negative maxMileage {} for status search", maxMileage);
        }
        RentalUtils.requirePositive(maxMileage, "max mileage");
        List<Car> result = this.stream().filter(c -> c.getStatus() == status)
                            .filter(c -> c.getMileage() <= maxMileage).toList();
        if (result.isEmpty()) {
            log.warn("Search by status '{}' and max mileage <= {} returned 0 cars", status, maxMileage);
        } else {
            log.info("Search by status '{}' and max mileage <= {} found {} cars", status, maxMileage, result.size());
        }
        return result;
    }

    public Optional<Car> findFirstAvailableByModel(String model) {
        if (model == null || model.isBlank()) {
            log.error("Search model parameter is null in findFirstAvailableByModel");
        }
        RentalUtils.requireNotEmpty(model, "model");
        Optional<Car> result = this.stream().filter(c -> c.getModel().toLowerCase().contains(model.strip().toLowerCase()))
                            .filter(c -> c.getStatus() == CarStatus.AVAILABLE).findFirst();
        result.ifPresentOrElse(
            car -> log.info("Search for first available car by model '{}' found 1 car ({})", model, car.getLicensePlate()),
            () -> log.warn("Search for first available car by model '{}' returned 0 cars", model)
        );
        return result;
    }

    public Map<CarStatus, List<Car>> groupByStatus() {
        Map<CarStatus, List<Car>> result = this.stream().collect(Collectors.groupingBy(Car::getStatus));
        if (result.isEmpty()) {
            log.warn("Grouped cars by status: 0 groups");
        } else {
            log.info("Grouped cars by status into {} groups", result.size());
        }
        return result;
    }

    public Map<CarStatus, Double> averageMileageByStatus() {
        Map<CarStatus, Double> result = this.stream().collect(Collectors.groupingBy(Car::getStatus, Collectors.averagingDouble(Car::getMileage)));
        if (result.isEmpty()) {
            log.warn("Calculated average mileage by status: 0 groups");
        } else {
            log.info("Calculated average mileage by status for {} groups", result.size());
        }
        return result;
    }

    public int totalMileage() {
        int total = this.stream().map(Car::getMileage).reduce(0, Integer::sum);
        if (size() == 0) {
            log.warn("Calculated total mileage on empty car repository: {}", total);
        } else {
            log.info("Calculated total mileage across {} cars: {}", size(), total);
        }
        return total;
    }
}
