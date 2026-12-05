package ua.rental.validator;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import ua.rental.model.Payment;

public class ValidPaymentDateValidator implements ConstraintValidator<ValidPaymentDate, Payment>  {
    @Override 
    public boolean isValid(Payment payment, ConstraintValidatorContext context) {
        if (payment == null || payment.paymentDate() == null || payment.rental() == null || payment.rental().startDate() == null) {
            return true;
        }
        return !payment.paymentDate().isBefore(payment.rental().startDate());
    }
}
