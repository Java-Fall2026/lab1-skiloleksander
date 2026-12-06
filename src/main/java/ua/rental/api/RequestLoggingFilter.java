package ua.rental.api;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.FilterChain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RequestLoggingFilter extends HttpFilter {
    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    @Override 
    protected void doFilter(HttpServletRequest req, HttpServletResponse resp, FilterChain chain) throws IOException, ServletException {
        long start = System.nanoTime();

        try {
            chain.doFilter(req, resp);
        } finally {
            long millis = (System.nanoTime() - start) / 1_000_000;
            String path = req.getRequestURI();
            if (req.getQueryString() != null) {
                path += "?" + req.getQueryString();
            }
            int status = resp.getStatus();
            if (status >= 500) {
                log.error("{} {} -> {} ({} ms)", req.getMethod(), path, status, millis);
            } else if (status >= 400) {
                log.warn("{} {} -> {} ({} ms)", req.getMethod(), path, status, millis);
            } else {
                log.info("{} {} -> {} ({} ms)", req.getMethod(), path, status, millis);
            }
        }
    }
}
