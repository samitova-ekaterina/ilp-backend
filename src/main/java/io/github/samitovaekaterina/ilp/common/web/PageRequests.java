package io.github.samitovaekaterina.ilp.common.web;

import org.springframework.boot.data.autoconfigure.web.DataWebProperties;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;

/** Reads the page a list is asked for from the parameters page and size alone. */
@Component
public class PageRequests {

    private static final String PAGE = "page";

    private static final String SIZE = "size";

    private final int usualSize;

    private final int largestSize;

    public PageRequests(DataWebProperties settings) {
        this.usualSize = settings.getPageable().getDefaultPageSize();
        this.largestSize = settings.getPageable().getMaxPageSize();
    }

    /**
     * Gives the number and the size of the page, without an order. Of a parameter given twice the first value is read.
     * A number below 0 counts as 0 and a size below 1 as the usual one. No size is larger than the largest one.
     */
    public Pageable from(MultiValueMap<String, String> parameters) {
        // A controller takes no Pageable of Spring: that one also reads sort and decodes its value once more.
        int size = whole(parameters.getFirst(SIZE));
        return PageRequest.of(
                Math.max(whole(parameters.getFirst(PAGE)), 0), Math.min(size < 1 ? usualSize : size, largestSize));
    }

    // As Spring Data reads it: a missing value and one that is no whole number up to 2147483647 are 0.
    private static int whole(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }
}
