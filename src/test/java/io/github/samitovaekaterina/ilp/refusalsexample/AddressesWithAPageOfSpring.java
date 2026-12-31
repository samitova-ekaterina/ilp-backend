package io.github.samitovaekaterina.ilp.refusalsexample;

import io.github.samitovaekaterina.ilp.common.web.Refuses;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;

/** Example methods of a controller: the rule must name each one that lets Spring read the page or the order. */
public class AddressesWithAPageOfSpring {

    @GetMapping("/example/pageable")
    @Refuses({})
    public void takesAPageable(Pageable page) {}

    @GetMapping("/example/page-request")
    @Refuses({})
    public void takesARequestOfAPage(PageRequest page) {}

    @GetMapping("/example/sort")
    @Refuses({})
    public void takesASort(Sort order) {}

    @RequestMapping("/example/second")
    @Refuses({})
    public void takesItAfterAName(String name, Pageable page) {}

    @GetMapping("/example/parameters")
    @Refuses({})
    public void takesTheParameters(MultiValueMap<String, String> parameters) {}

    @ModelAttribute
    public void fillsTheModelFromAPage(Pageable page) {}

    @InitBinder
    public void preparesTheBindingWithAPage(Pageable page) {}

    @ExceptionHandler
    public void answersAFaultWithAPage(IllegalStateException fault, Sort order) {}

    public void isNoAddress(Pageable page) {}
}
