package ua.rental.model;

import java.util.Comparator;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import ua.rental.util.RentalUtils;

public class Car implements Comparable<Car> {
    private static final int MAX_YEAR = 2026;    //had to add a constant because @Max doesn't accept java.time.Year.now().getValue()

    @NotBlank(message = "Номерний знак автомобіля не має бути порожнім")
    private String licensePlate;

    @NotBlank(message = "Назва моделі автомобіля не має бути порожньою")
    private String model;

    @Min(value = 1900, message = "Рік випуску має бути не менше 1900")
    @Max(value = MAX_YEAR, message = "Рік випуску не може перевищувати " + MAX_YEAR)
    private int year;

    @Min(value = 0, message = "Пробіг автомобіля не може бути від'ємним")
    @Max(value = 2000000, message = "Пробіг автомобіля не може перевищувати 2 000 000")
    private int mileage;

    @NotNull(message = "Стан автомобіля не може бути порожнім")
    private CarStatus status;

    private Car(String licensePlate, String model, int year, int mileage, CarStatus status) {
        super();
        this.licensePlate = licensePlate != null ? RentalUtils.normalize(licensePlate) : null;
        this.model = model != null ? model.trim() : null;
        this.year = year;
        setMileage(mileage);
        setStatus(status);
    }

    @JsonCreator 
    public static Car of(
        @JsonProperty("licensePlate")
        String licensePlate,

        @JsonProperty("model")
        String model,
        
        @JsonProperty("year")
        int year,

        @JsonProperty("mileage")
        int mileage,

        @JsonProperty("status")
        CarStatus status) {
        return new Car(licensePlate, model, year, mileage, status);
    }

    public String getLicensePlate() {
        return licensePlate;
    }

    public String getModel() {
        return model;
    }

    public int getYear() {
        return year;
    }

    public int getMileage() {
        return mileage;
    }

    public CarStatus getStatus() {
        return status;
    }

    public final void setMileage(int mileage) {
        this.mileage = mileage;
    }

    public final void setStatus(CarStatus status) {
        this.status = status;
    }

    @Override 
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || o.getClass() != this.getClass()) return false;
        Car car = (Car) o;
        return Objects.equals(licensePlate, car.licensePlate);
    }

    @Override 
    public int hashCode() {
        return Objects.hash(licensePlate);
    }

    @Override
    public String toString() {
        return "Class: " + getClass().getSimpleName() + "\nlicensePlate: " + licensePlate + "\nmodel: " + model
            + "\nyear: " + year + "\nmileage: " + mileage + "\nstatus: " + status;
    }

    @Override 
    public int compareTo(Car car) {
        RentalUtils.requireNotNull(car, "car");
        return Comparator.nullsLast(String::compareTo).compare(this.licensePlate, car.licensePlate);
    }
}
