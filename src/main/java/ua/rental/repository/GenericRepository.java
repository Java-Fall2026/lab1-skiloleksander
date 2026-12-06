package ua.rental.repository;

import java.util.Map;
import java.util.List;

import ua.rental.exception.DuplicateIdentityException;
import ua.rental.util.RentalUtils;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GenericRepository<T> {
    private final String name;
    private final IdentityExtractor<T> extractor;
    private final Map<String, T> storage;

    private static final Logger log = LoggerFactory.getLogger(GenericRepository.class);

    public GenericRepository(String name, IdentityExtractor<T> extractor) {
        RentalUtils.requireNotNull(extractor, "extractor");
        RentalUtils.requireNotEmpty(name, "name");
        this.name = name;
        this.extractor = extractor;
        this.storage = new ConcurrentHashMap<>();
    }

    private String getIdentity(T item) {
        String identity = identityOf(item);
        RentalUtils.requireNotEmpty(identity, "identity");
        return identity;
    }

    public void add(T item) {
        String identity = getIdentity(item);
        if (storage.putIfAbsent(identity, item) != null) {
            log.error("Duplicate identity '{}' in repository '{}'", identity, name);
            throw new DuplicateIdentityException("Duplicate identity " + identity + " in repository " + name);
        }
        log.info("Item '{}' is added successfully to repository '{}'", identity, name);
    }

    public boolean addIfAbsent(T item) {
        String identity = getIdentity(item);
        if (storage.putIfAbsent(identity, item) != null) {
            log.warn("Skipping duplicate of '{}' in repository '{}'", identity, name);
            return false;
        }
        log.info("Item '{}' is added successfully to repository '{}'", identity, name);
        return true;
    }

    public void addAll(Collection<? extends T> items) {
        RentalUtils.requireNotNull(items, "items");
        for (T item : items) {
            addIfAbsent(item);
        }
    }

    public boolean removeByIdentity(String identity) {
        if (identity == null) {
            return false;
        }
        if (storage.remove(identity) != null) {
            log.info("Item '{}' is removed successfully from repository '{}'", identity, name);
            return true;
        }
        log.warn("Item '{}' is not found in repository '{}'", identity, name);
        return false;
    }

    public Optional<T> findByIdentity(String identity) {
        if (identity == null) {
            return Optional.empty();
        }
        T item = storage.get(identity);
        if (item != null) {
            log.info("Item '{}' is found successfully in repository '{}'", identity, name);
        } else {
            log.warn("Item '{}' is not found in repository '{}'", identity, name);
        }
        return Optional.ofNullable(item);
    }

    public List<T> findAll() {
        return List.copyOf(storage.values());
    }

    public int size() {
        return storage.size();
    }

    public List<T> findAllSorted(Comparator<T> comparator) {
        if (comparator == null) {
            log.error("Comparator cannot be null when sorting repository '{}'", name);
        }
        RentalUtils.requireNotNull(comparator, "comparator");
        List<T> sortedList = storage.values().stream().sorted(comparator).toList();
        if (sortedList.isEmpty()) {
            log.warn("Sorted repository '{}' by custom comparator, returned 0 elements", name);
        } else {
            log.info("Sorted repository '{}' by custom comparator, returned {} elements", name, sortedList.size());
        }
        return sortedList;
    }

    public List<T> findAllSortedByIdentity(SortOrder order) {
        if (order == null) {
            log.error("Sort order cannot be null when sorting repository '{}' by identity", name);
        }
        RentalUtils.requireNotNull(order, "order");
        Stream<Map.Entry<String, T>> stream = storage.entrySet().stream();
        Stream<Map.Entry<String, T>> sortedStream;
        if (order == SortOrder.ASC) {
            sortedStream = stream.sorted(Map.Entry.comparingByKey());
        } else {
            sortedStream = stream.sorted(Map.Entry.comparingByKey(Comparator.reverseOrder()));
        }
        List<T> sortedList = sortedStream.map(Map.Entry::getValue).toList();
        if (sortedList.isEmpty()) {
            log.warn("Sorted repository '{}' by identity ({}), returned 0 elements", name, order);
        } else {
            log.info("Sorted repository '{}' by identity ({}), returned {} elements", name, order, sortedList.size());
        }
        return sortedList;
    }

    public Stream<T> stream() {
        return storage.values().stream();
    }

    public boolean replace(T item) {
        String identity = getIdentity(item);
        return storage.replace(identity, item) != null;
    }

    public String identityOf(T item) {
        RentalUtils.requireNotNull(item, "item");
        return extractor.identityOf(item);
    }
}
