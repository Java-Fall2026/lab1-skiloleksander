package ua.rental.model;

import java.util.Map;

public record PaymentStats(int size, double totalPaymentAmount, Map<PaymentMethod, Long> countByMethod) {
    public PaymentStats {}
}
