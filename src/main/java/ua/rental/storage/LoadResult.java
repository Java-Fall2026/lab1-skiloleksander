package ua.rental.storage;

import java.util.List;

public record LoadResult(int readCount, int addedCount, List<String> rejected) {
    public LoadResult {
        rejected = List.copyOf(rejected);
    }
}
