package io.github.samitovaekaterina.ilp.refusalsexample;

import io.github.samitovaekaterina.ilp.common.web.Refuses;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Example addresses that change something: the rule must name each one that hides the type of its answer. */
public class AddressesThatChangeAndAnswer {

    @PostMapping("/example/hidden-post")
    @Refuses({})
    public String hidesTheTypeOfAPost() {
        return "";
    }

    @PutMapping("/example/hidden-put")
    @Refuses({})
    public ResponseEntity<String> hidesTheTypeOfAPut() {
        return ResponseEntity.ok("");
    }

    @PatchMapping("/example/hidden-patch")
    @Refuses({})
    public String hidesTheTypeOfAPatch() {
        return "";
    }

    @DeleteMapping("/example/hidden-delete")
    @Refuses({})
    public String hidesTheTypeOfADelete() {
        return "";
    }

    @RequestMapping("/example/hidden-any")
    @Refuses({})
    public String hidesTheTypeOfAnyRequest() {
        return "";
    }

    @PostMapping(path = "/example/any", produces = MediaType.ALL_VALUE)
    @Refuses({})
    public String namesAnyType() {
        return "";
    }

    @PostMapping(
            path = "/example/text",
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.TEXT_PLAIN_VALUE})
    @Refuses({})
    public String namesATextToo() {
        return "";
    }

    @GetMapping("/example/read")
    @Refuses({})
    public String onlyReads() {
        return "";
    }

    @PostMapping(path = "/example/named", produces = MediaType.APPLICATION_JSON_VALUE)
    @Refuses({})
    public String namesItsType() {
        return "";
    }

    @PostMapping("/example/empty")
    @Refuses({})
    public ResponseEntity<Void> answersWithoutABody() {
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/example/nothing")
    @Refuses({})
    public void answersNothing() {}
}
