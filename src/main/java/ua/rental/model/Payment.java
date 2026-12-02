package ua.rental.model;

import java.time.LocalDate;
import java.util.Comparator;

import ua.rental.util.RentalUtils;

public record Payment(String paymentId, Rental rental, double amount, LocalDate paymentDate, PaymentMethod paymentMethod) implements Comparable<Payment> {
    public Payment {
        RentalUtils.requireNotEmpty(paymentId, "payment id");
        RentalUtils.requireNotNull(rental, "rental");
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be greater than 0, got: " + amount);
        }
        if (paymentDate == null || paymentDate.isBefore(rental.startDate())) {
            throw new IllegalArgumentException("Payment date cannot be null or before the rental start date, got: "
                + paymentDate);
        }
        RentalUtils.requireNotNull(paymentMethod, "payment method");
    }

    private static final Comparator<Rental> RENTAL_COMPARATOR = Comparator
                                                                .comparing(Rental::car)
                                                                .thenComparing(Rental::customer, 
                                                                    Comparator.comparing(Customer::driverLicense)
                                                                    .thenComparing(Customer::lastName)
                                                                    .thenComparing(Customer::firstName)
                                                                    .thenComparing(Customer::birthDate))
                                                                .thenComparing(Rental::branch,
                                                                    Comparator.comparing(Branch::name)
                                                                    .thenComparing(Branch::location))
                                                                .thenComparing(Rental::startDate)
                                                                .thenComparing(Rental::endDate);

    private static final Comparator<Payment> PAYMENT_COMPARATOR = Comparator
                                                                  .comparing(Payment::paymentId)
                                                                  .thenComparing(Payment::rental, RENTAL_COMPARATOR)
                                                                  .thenComparingDouble(Payment::amount)
                                                                  .thenComparing(Payment::paymentDate)
                                                                  .thenComparing(Payment::paymentMethod);

    @Override
    public int compareTo(Payment payment) {
        return PAYMENT_COMPARATOR.compare(this, payment);
    }
}
