package ua.rental.validator;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Payload;
import jakarta.validation.Constraint;

@Constraint(validatedBy = ValidPaymentDateValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented 
public @interface ValidPaymentDate {
    String message() default "Дата платежу не може бути раніше дати початку оренди";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
