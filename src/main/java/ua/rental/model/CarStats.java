package ua.rental.model;

import java.util.Map;

public record CarStats(int size, int totalMileage, Map<CarStatus, Double> averageMileageByStatus) {
    public CarStats {}
}
