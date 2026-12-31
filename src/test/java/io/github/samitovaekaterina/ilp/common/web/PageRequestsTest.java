package io.github.samitovaekaterina.ilp.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.data.autoconfigure.web.DataWebProperties;
import org.springframework.core.MethodParameter;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.context.request.ServletWebRequest;

class PageRequestsTest {

    private final PageRequests pages = new PageRequests(sizes(20, 100));

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "none",
            value = {
                "none        | none        | 0          | 20",
                "none        | 5           | 0          | 5",
                "'\u0663'   | '\u0665'   | 3          | 5",
                "0           | 1           | 0          | 1",
                "3           | 50          | 3          | 50",
                "+4          | +7          | 4          | 7",
                "007         | 008         | 7          | 8",
                "2147483647  | 100         | 2147483647 | 100",
                "2147483648  | 2           | 0          | 2",
                "-1          | 2           | 0          | 2",
                "-2147483648 | 2           | 0          | 2",
                "-2147483649 | 2           | 0          | 2",
                "1.5         | 2           | 0          | 2",
                "first       | 2           | 0          | 2",
                "''          | 2           | 0          | 2",
                "' 1'        | 2           | 0          | 2",
                "'1 '        | 2           | 0          | 2",
                "%           | 2           | 0          | 2",
                "%31         | 2           | 0          | 2",
                "'1\u0000'  | 2           | 0          | 2",
                "1           | 99          | 1          | 99",
                "1           | 100         | 1          | 100",
                "1           | 101         | 1          | 100",
                "1           | 2147483647  | 1          | 100",
                "1           | 2147483648  | 1          | 20",
                "1           | 99999999999 | 1          | 20",
                "1           | 0           | 1          | 20",
                "1           | -5          | 1          | 20",
                "1           | many        | 1          | 20",
                "1           | ''          | 1          | 20",
                "1           | ' 5'        | 1          | 20",
                "1           | %           | 1          | 20",
                "1           | 5%          | 1          | 20",
                "1           | '\u200B5'  | 1          | 20",
                "1           | none        | 1          | 20"
            })
    void theNumberAndTheSizeAreReadAsSpringDataReadsThem(String page, String size, int number, int rows)
            throws Exception {
        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (page != null) {
            parameters.add("page", page);
            request.addParameter("page", page);
        }
        if (size != null) {
            parameters.add("size", size);
            request.addParameter("size", size);
        }

        Pageable asked = pages.from(parameters);

        assertThat(asked.getPageNumber()).isEqualTo(number);
        assertThat(asked.getPageSize()).isEqualTo(rows);
        assertThat(asked.getSort().isSorted()).isFalse();
        // The rules are those of Spring Data: the two readings of the same request agree.
        Pageable ofSpring = ofSpring(request);
        assertThat(asked.getPageNumber()).isEqualTo(ofSpring.getPageNumber());
        assertThat(asked.getPageSize()).isEqualTo(ofSpring.getPageSize());
    }

    @Test
    void ofAParameterGivenTwiceTheFirstValueIsRead() {
        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.add("page", "1");
        parameters.add("page", "2");
        parameters.add("size", "3");
        parameters.add("size", "4");

        assertThat(pages.from(parameters).getPageNumber()).isEqualTo(1);
        assertThat(pages.from(parameters).getPageSize()).isEqualTo(3);
    }

    @Test
    void theUsualAndTheLargestSizeAreThoseOfTheSettings() {
        PageRequests small = new PageRequests(sizes(7, 9));
        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();

        assertThat(small.from(parameters).getPageSize()).isEqualTo(7);
        parameters.set("size", "9");
        assertThat(small.from(parameters).getPageSize()).isEqualTo(9);
        parameters.set("size", "10");
        assertThat(small.from(parameters).getPageSize()).isEqualTo(9);
        parameters.set("size", "0");
        assertThat(small.from(parameters).getPageSize()).isEqualTo(7);
    }

    // Spring Data does the same: a usual size set over the largest one is cut to it.
    @Test
    void theUsualSizeIsNotLargerThanTheLargestOne() {
        PageRequests odd = new PageRequests(sizes(50, 10));
        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();

        assertThat(odd.from(parameters).getPageSize()).isEqualTo(10);
        parameters.set("size", "0");
        assertThat(odd.from(parameters).getPageSize()).isEqualTo(10);
        parameters.set("size", "7");
        assertThat(odd.from(parameters).getPageSize()).isEqualTo(7);
    }

    // The parameter sort is not read at all: a value Spring Data cannot decode is no fault here.
    @Test
    void theOrderOfARequestIsNotRead() {
        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.add("sort", "%");
        parameters.add("sort", "name,desc");
        parameters.add("size", "5");

        assertThat(pages.from(parameters).getSort().isSorted()).isFalse();
        assertThat(pages.from(parameters).getPageSize()).isEqualTo(5);
    }

    private static DataWebProperties sizes(int usual, int largest) {
        DataWebProperties settings = new DataWebProperties();
        settings.getPageable().setDefaultPageSize(usual);
        settings.getPageable().setMaxPageSize(largest);
        return settings;
    }

    private static Pageable ofSpring(MockHttpServletRequest request) throws Exception {
        PageableHandlerMethodArgumentResolver resolver = new PageableHandlerMethodArgumentResolver();
        resolver.setMaxPageSize(100);
        MethodParameter place =
                new MethodParameter(PageRequestsTest.class.getDeclaredMethod("takesAPage", Pageable.class), 0);
        return resolver.resolveArgument(place, null, new ServletWebRequest(request), null);
    }

    @SuppressWarnings("unused")
    private static void takesAPage(Pageable page) {
        // Only its parameter is needed: Spring Data resolves a page for it.
    }
}
