package ua.rental.api;

import java.io.IOException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ua.rental.exception.BadRequestException;
import ua.rental.exception.MethodNotAllowedException;
import ua.rental.exception.NotFoundException;
import ua.rental.model.Car;
import ua.rental.model.CarStats;
import ua.rental.repository.CarRepository;
import ua.rental.repository.SortOrder;
import ua.rental.util.RentalUtils;

public class CarServlet extends HttpServlet {
    private static final String BASE_PATH = "/api/cars";

    private static final Map<String, Comparator<Car>> SORT_COMPARATORS = Map.of(
        "licensePlate", Comparator.comparing(Car::getLicensePlate, String.CASE_INSENSITIVE_ORDER),
        "model", Comparator.comparing(Car::getModel, String.CASE_INSENSITIVE_ORDER).thenComparing(Car::getLicensePlate),
        "year", Comparator.comparingInt(Car::getYear).thenComparing(Car::getLicensePlate),
        "mileage", Comparator.comparingInt(Car::getMileage).thenComparing(Car::getLicensePlate),
        "status", Comparator.comparing(Car::getStatus).thenComparing(Car::getLicensePlate)
    );

    private final CarRepository repository;
    private final JsonSupport json;

    public CarServlet(CarRepository repository, JsonSupport json) {
        RentalUtils.requireNotNull(repository, "repository");
        RentalUtils.requireNotNull(json, "json");
        this.repository = repository;
        this.json = json;
    }

    @Override 
    protected void service(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        switch (req.getMethod()) {
            case "GET" -> handleGet(req, resp);
            case "POST" -> handlePost(req, resp);
            case "PUT" -> handlePut(req, resp);
            case "DELETE" -> handleDelete(req, resp);
            default -> throw new MethodNotAllowedException("Unsupported method: " + req.getMethod());
        }
    }

    private void handleGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Optional<String> idOpt = RequestHelper.extractId(req);

        if (idOpt.isEmpty()) {
            handleGetCollection(req, resp);
            return;
        }

        String id = idOpt.get();

        if ("stats".equals(id)) {
            CarStats stats = new CarStats(
                repository.size(),
                repository.totalMileage(),
                repository.averageMileageByStatus()
            );
            json.write(resp, HttpServletResponse.SC_OK, stats);
            return;
        }

        Car car = repository.findByIdentity(id).orElseThrow(() -> new NotFoundException("Car not found: " + id));
        json.write(resp, HttpServletResponse.SC_OK, car);
    }

    private void handleGetCollection(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String sort = req.getParameter("sort");
        String orderRaw = req.getParameter("order");
        String model = req.getParameter("model");
        Integer minYear = RequestHelper.parseOptionalInt(req.getParameter("minYear"), "minYear");
        Integer maxYear = RequestHelper.parseOptionalInt(req.getParameter("maxYear"), "maxYear");
        Integer limit = RequestHelper.parseLimit(req.getParameter("limit"));
        Integer offset = RequestHelper.parseOffset(req.getParameter("offset"));

        SortOrder order = RequestHelper.parseSortOrder(orderRaw);

        List<Car> result;
        if (sort != null) {
            Comparator<Car> comparator = SORT_COMPARATORS.get(sort);
            if (comparator == null) {
                throw new BadRequestException("Unknown sort field: " + sort);
            }
            if (order == SortOrder.DESC) {
                comparator = comparator.reversed();
            }
            result = repository.findAllSorted(comparator);
        } else if (orderRaw != null) {
            result = repository.findAllSortedByIdentity(order);
        } else {
            result = repository.findAll();
        }

        if (model != null) {
            if (model.isBlank()) {
                throw new BadRequestException("Parameter 'model' must not be blank");
            }
            Set<Car> byModel = new HashSet<>(repository.findByModelContaining(model));
            result = result.stream().filter(byModel::contains).toList();
        }

        if (minYear != null || maxYear != null) {
            int from = minYear != null ? minYear : Integer.MIN_VALUE;
            int to = maxYear != null ? maxYear : Integer.MAX_VALUE;
            if (from > to) {
                throw new BadRequestException("minYear cannot be greater than maxYear");
            }
            Set<Car> byYear = new HashSet<>(repository.findTopNewestByYearRange(from, to, Integer.MAX_VALUE));
            result = result.stream().filter(byYear::contains).toList();
        }

        result = RequestHelper.paginate(result, limit, offset);

        json.write(resp, HttpServletResponse.SC_OK, result);
    }

    private void handlePost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        if (RequestHelper.extractId(req).isPresent()) {
            throw new MethodNotAllowedException("POST is not allowed on item endpoint");
        }
        Car car = json.readValid(req, Car.class);
        repository.add(car);
        String id = repository.identityOf(car);
        resp.setHeader("Location", BASE_PATH + "/" + RequestHelper.encodePathSegment(id));
        json.write(resp, HttpServletResponse.SC_CREATED, car);
    }

    private void handlePut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String id = RequestHelper.extractId(req).orElseThrow(() -> new MethodNotAllowedException("PUT requires an item id in path"));
        if ("stats".equals(id)) {
            throw new MethodNotAllowedException(req.getMethod() + " is not allowed on stats endpoint");
        }
        Car car = json.readValid(req, Car.class);
        String bodyId = repository.identityOf(car);
        if (!id.equals(bodyId)) {
            throw new BadRequestException("Identity in path (" + id + ") does not match body (" + bodyId + ")");
        }
        if (!repository.replace(car)) {
            throw new NotFoundException("Car not found: " + id);
        }
        json.write(resp, HttpServletResponse.SC_OK, car);
    }

    private void handleDelete(HttpServletRequest req, HttpServletResponse resp) {
        String id = RequestHelper.extractId(req).orElseThrow(() -> new MethodNotAllowedException("DELETE requires an item id in path"));
        if ("stats".equals(id)) {
            throw new MethodNotAllowedException(req.getMethod() + " is not allowed on stats endpoint");
        }
        if (!repository.removeByIdentity(id)) {
            throw new NotFoundException("Car not found " + id);
        }
        resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }
}
