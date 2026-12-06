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
import ua.rental.model.Payment;
import ua.rental.model.PaymentStats;
import ua.rental.repository.PaymentRepository;
import ua.rental.repository.SortOrder;
import ua.rental.util.RentalUtils;

public class PaymentServlet extends HttpServlet {
    private static final String BASE_PATH = "/api/payments";

    private static final Map<String, Comparator<Payment>> SORT_COMPARATORS = Map.of(
        "paymentId", Comparator.comparing(Payment::paymentId, String.CASE_INSENSITIVE_ORDER),
        "amount", Comparator.comparingDouble(Payment::amount).thenComparing(Payment::paymentId),
        "paymentDate", Comparator.comparing(Payment::paymentDate).thenComparing(Payment::paymentId),
        "paymentMethod", Comparator.comparing(Payment::paymentMethod).thenComparing(Payment::paymentId),
        "lastName", Comparator.comparing((Payment p) -> p.rental().customer().lastName(), String.CASE_INSENSITIVE_ORDER).thenComparing(Payment::paymentId)
    );

    private final PaymentRepository repository;
    private final JsonSupport json;

    public PaymentServlet(PaymentRepository repository, JsonSupport json) {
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
            PaymentStats stats = new PaymentStats(
                repository.size(),
                repository.totalPaymentAmount(),
                repository.countByMethod()
            );
            json.write(resp, HttpServletResponse.SC_OK, stats);
            return;
        }

        Payment payment = repository.findByIdentity(id).orElseThrow(() -> new NotFoundException("Payment not found: " + id));
        json.write(resp, HttpServletResponse.SC_OK, payment);
    }

    private void handleGetCollection(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String sort = req.getParameter("sort");
        String orderRaw = req.getParameter("order");
        String driverLicense = req.getParameter("driverLicense");
        Double minAmount = RequestHelper.parseOptionalDouble(req.getParameter("minAmount"), "minAmount");
        Double maxAmount = RequestHelper.parseOptionalDouble(req.getParameter("maxAmount"), "maxAmount");
        Integer limit = RequestHelper.parseLimit(req.getParameter("limit"));
        Integer offset = RequestHelper.parseOffset(req.getParameter("offset"));

        SortOrder order = RequestHelper.parseSortOrder(orderRaw);

        List<Payment> result;
        if (sort != null) {
            Comparator<Payment> comparator = SORT_COMPARATORS.get(sort);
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

        if (driverLicense != null) {
            if (driverLicense.isBlank()) {
                throw new BadRequestException("Parameter 'driverLicense' must not be blank");
            }
            Set<Payment> byDriverLicense = new HashSet<>(repository.findByCustomerDrivingLicense(driverLicense));
            result = result.stream().filter(byDriverLicense::contains).toList();
        }

        if (minAmount != null || maxAmount != null) {
            double from = minAmount != null ? minAmount : -Double.MAX_VALUE;
            double to = maxAmount != null ? maxAmount : Double.MAX_VALUE;
            if (from > to) {
                throw new BadRequestException("minAmount cannot be greater than maxAmount");
            }
            Set<Payment> byAmount = new HashSet<>(repository.findByAmountRange(from, to));
            result = result.stream().filter(byAmount::contains).toList();
        }

        result = RequestHelper.paginate(result, limit, offset);

        json.write(resp, HttpServletResponse.SC_OK, result);
    }

    private void handlePost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        if (RequestHelper.extractId(req).isPresent()) {
            throw new MethodNotAllowedException("POST is not allowed on item endpoint");
        }
        Payment payment = json.readValid(req, Payment.class);
        repository.add(payment);
        String id = repository.identityOf(payment);
        resp.setHeader("Location", BASE_PATH + "/" + RequestHelper.encodePathSegment(id));
        json.write(resp, HttpServletResponse.SC_CREATED, payment);
    }

    private void handlePut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String id = RequestHelper.extractId(req).orElseThrow(() -> new MethodNotAllowedException("PUT requires an item id in path"));
        if ("stats".equals(id)) {
            throw new MethodNotAllowedException(req.getMethod() + " is not allowed on stats endpoint");
        }
        Payment payment = json.readValid(req, Payment.class);
        String bodyId = repository.identityOf(payment);
        if (!id.equals(bodyId)) {
            throw new BadRequestException("Identity in path (" + id + ") does not match body (" + bodyId + ")");
        }
        if (!repository.replace(payment)) {
            throw new NotFoundException("Payment not found: " + id);
        }
        json.write(resp, HttpServletResponse.SC_OK, payment);
    }

    private void handleDelete(HttpServletRequest req, HttpServletResponse resp) {
        String id = RequestHelper.extractId(req).orElseThrow(() -> new MethodNotAllowedException("DELETE requires an item id in path"));
        if ("stats".equals(id)) {
            throw new MethodNotAllowedException(req.getMethod() + " is not allowed on stats endpoint");
        }
        if (!repository.removeByIdentity(id)) {
            throw new NotFoundException("Payment not found: " + id);
        }
        resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }
}
