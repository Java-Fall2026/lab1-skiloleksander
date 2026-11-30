package ua.rental.repository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ua.rental.model.Payment;
import ua.rental.model.PaymentMethod;
import ua.rental.model.Rental;
import ua.rental.util.RentalUtils;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.stream.Collectors;

import java.time.LocalDate;

public class PaymentRepository extends GenericRepository<Payment> {
    private static final Logger log = LoggerFactory.getLogger(PaymentRepository.class);

    public PaymentRepository() {
        super("payments", Payment::paymentId);
    }

    public List<Payment> findAllSortedByAmount() {
        List<Payment> result = findAllSorted(Comparator.comparingDouble(Payment::amount));
        if (result.isEmpty()) {
            log.warn("Sorted payments by amount ASC, returned 0 elements");
        } else {
            log.info("Sorted payments by amount ASC, returned {} elements", result.size());
        }
        return result;
    }

    public List<Payment> findAllSortedByDateThenAmount() {
        List<Payment> result = findAllSorted(Comparator.comparing(Payment::paymentDate).reversed().thenComparingDouble(Payment::amount));
        if (result.isEmpty()) {
            log.warn("Sorted payments by paymentDate DESC then amount ASC, returned 0 elements");
        } else {
            log.info("Sorted payments by paymentDate DESC then amount ASC, returned {} elements", result.size());
        }
        return result;
    }

    public List<Payment> findAllSortedByLastName() {
        List<Payment> result = findAllSorted(Comparator.comparing((Payment p) -> p.rental().customer().lastName(), String.CASE_INSENSITIVE_ORDER));
        if (result.isEmpty()) {
            log.warn("Sorted payments by customer lastName ASC (case-insensitive), returned 0 elements");
        } else {
            log.info("Sorted payments by customer lastName ASC (case-insensitive), returned {} elements", result.size());
        }
        return result;
    }

    public List<Payment> findByCustomerDrivingLicense(String query) {
        if (query == null || query.isBlank()) {
            log.error("Search query for customer driver license is null");
        }
        RentalUtils.requireNotEmpty(query, "query");
        List<Payment> result = this.stream().filter(p-> p.rental().customer().driverLicense().equalsIgnoreCase(query.strip())).toList();
        if (result.isEmpty()) {
            log.warn("Search by customer driver license '{}' returned 0 payments", query);
        } else {
            log.info("Search by customer driver license '{}' found {} payments", query, result.size());
        }
        return result;
    }
    
    public List<Payment> findByAmountRange(double min, double max) {
        if(min > max) {
            log.error("Invalid range; from is greater than to ([{}..{}])", min, max);
            throw new IllegalArgumentException("Start of range should be less than end, got: [" + min + ".." + max + "]");
        }
        List<Payment> result = this.stream().filter(p -> p.amount() >= min && p.amount() <= max).toList();
        if (result.isEmpty()) {
            log.warn("Search by amount range [{}..{}] returned 0 payments", min, max);
        } else {
            log.info("Search by amount range [{}..{}] found {} payments", min, max, result.size());
        }
        return result;
    }
    
    public List<Rental> findRentalsByPaymentMethodAndDate(PaymentMethod method, LocalDate date) {
        if (method == null) {
            log.error("Payment method for rental is null");
        }
        RentalUtils.requireNotNull(method, "method");
        if (date == null) {
            log.error("Payment date for rental is null");
        }
        RentalUtils.requireNotNull(date, "date");
        List<Rental> result = this.stream().filter(p -> p.paymentMethod() == method)
                                           .filter(p -> p.paymentDate().equals(date))
                                           .map(Payment::rental).distinct().toList();
        if (result.isEmpty()) {
            log.warn("Search for rentals by payment method '{}' and date '{}' returned 0 rentals", method, date);
        } else {
            log.info("Search for rentals by payment method '{}' and date '{}' found {} rentals", method, date, result.size());
        }
        return result;
    }

    public Optional<Payment> findByPaymentId(String query) {
        if (query == null || query.isBlank()) {
            log.error("Search query for payment ID cannot be null or blank");
        }
        RentalUtils.requireNotEmpty(query, "query");
        Optional<Payment> result = this.stream().filter(p -> p.paymentId().equalsIgnoreCase(query.strip())).findFirst();
        result.ifPresentOrElse(
            payment -> log.info("Search by payment ID '{}' found 1 payment", query),
            () -> log.warn("Search by payment ID '{}' returned 0 payments", query)
        );
        return result;
    }

    public Map<PaymentMethod, List<Payment>> groupByMethod() {
        Map<PaymentMethod, List<Payment>> result = this.stream().collect(Collectors.groupingBy(Payment::paymentMethod));
        if (result.isEmpty()) {
            log.warn("Grouped payments by payment method: 0 groups");
        } else {
            log.info("Grouped payments by payment method into {} groups", result.size());
        }
        return result;
    }

    public Map<PaymentMethod, Long> countByMethod() {
        Map<PaymentMethod, Long> result = this.stream().collect(Collectors.groupingBy(Payment::paymentMethod, Collectors.counting()));
        if (result.isEmpty()) {
            log.warn("Counted payments by payment method: 0 groups");
        } else {
            log.info("Counted payments by payment method for {} groups", result.size());
        }
        return result;
    }

    public double totalPaymentAmount() {
        double total = this.stream().map(Payment::amount).reduce(0.0, Double::sum);
        if (size() == 0) {
            log.warn("Calculated total payment amount on empty payment repository: {}", total);
        } else {
            log.info("Calculated total payment amount across {} payments: {}", size(), total);
        }
        return total;
    }
}
