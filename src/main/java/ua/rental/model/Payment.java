package ua.rental.model;

import java.time.LocalDate;
import java.util.Comparator;

import ua.rental.validator.ValidPaymentDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;

@ValidPaymentDate
public record Payment(
    @NotBlank(message = "ID платежу не може бути порожнім")
    String paymentId,

    @NotNull(message = "Оренда не може бути порожньою")
    @Valid 
    Rental rental,

    @Positive(message = "Сума платежу має бути більшою за нуль")
    double amount,

    @NotNull(message = "Дата платежу не може бути порожньою")
    @PastOrPresent(message = "Дата платежу не може бути в майбутньому")
    LocalDate paymentDate,

    @NotNull(message = "Спосіб оплати не може бути порожнім")
    PaymentMethod paymentMethod) implements Comparable<Payment> {
    public Payment {}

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
