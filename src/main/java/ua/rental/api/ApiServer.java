package ua.rental.api;

import java.util.EnumSet;

import org.eclipse.jetty.ee10.servlet.FilterHolder;
import org.eclipse.jetty.ee10.servlet.ServletContextHandler;
import org.eclipse.jetty.ee10.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.Validator;
import ua.rental.exception.NotFoundException;
import ua.rental.repository.CarRepository;
import ua.rental.repository.PaymentRepository;
import ua.rental.storage.ObjectMapperFactory;

public class ApiServer {
    private final Server server;
    private final ServerConnector connector;
    private final ValidatorFactory validatorFactory;

    public ApiServer(int port, CarRepository cars, PaymentRepository payments) {
        this.server = new Server();
        this.connector = new ServerConnector(server);
        this.connector.setPort(port);
        this.server.addConnector(connector);

        this.validatorFactory = Validation.buildDefaultValidatorFactory();
        Validator validator = validatorFactory.getValidator();
        ObjectMapper mapper = ObjectMapperFactory.createJsonMapper();
        JsonSupport json = new JsonSupport(mapper, validator);

        ServletContextHandler context = new ServletContextHandler();
        context.setContextPath("/");

        context.addFilter(new FilterHolder(new RequestLoggingFilter()), "/*", EnumSet.of(DispatcherType.REQUEST));
        context.addFilter(new FilterHolder(new ErrorHandlingFilter(json)), "/*", EnumSet.of(DispatcherType.REQUEST));

        context.addServlet(new ServletHolder(new CarServlet(cars, json)), "/api/cars/*");
        context.addServlet(new ServletHolder(new PaymentServlet(payments, json)), "/api/payments/*");
        context.addServlet(new ServletHolder(new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse resp) {
                throw new NotFoundException("Endpoint not found: " + req.getRequestURI());
            }
        }), "/");

        server.setHandler(context);
    }

    public void start() throws Exception {
        server.start();
    }

    public void stop() throws Exception {
        try {
            server.stop();
        } finally {
            validatorFactory.close();
        }
    }

    public int port() {
        return connector.getLocalPort();
    }
}
