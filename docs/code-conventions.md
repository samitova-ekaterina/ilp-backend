# Code conventions

These rules apply to the descriptions in the code of the server, in `src/main/java`. The fast test `JavadocRulesTest` checks all of them that a program can check. Whether a method needs a description is checked in code review.

## When a description is written

Every class, record, interface and enum has a description of one sentence, a nested one too. A field description, where a field has one, is one sentence as well.

A method or a constructor has one only when it shows at least one of four signs:

- it refuses the user;
- it does more than its name says, such as sending a letter, writing to the log or changing other rows;
- an input means more than its type and name show, or something must be done before the call;
- it answers in units or in a time zone.

A method with `@GetMapping`, `@PostMapping` or another mapping has no description in the code: its address is described with `@Operation`.

## How a description is written

A method or constructor description begins with one sentence on what it does. Its first word is a verb in the third person, such as "Saves" or "Is", and never "Refuses". Then comes one short sentence for each sign the method shows. A sentence about a refusal begins with "Refuses". A method or constructor description has no colons or semicolons, so each thought is a sentence of its own.

Block tags such as `@param`, `@return` and `@throws` are not used: the sentences name what matters.

A sentence has at most 20 words, and a method or constructor description at most 80. A link `{@link ...}` or a piece of code `{@code ...}` counts as one word.

The one who works with the application is "the user"; the roles are "learner" and "teacher". The words "person", "people", "This method", "This class", "This endpoint", "e.g." and "i.e." are not used; "personal" is allowed.

The em dash and the en dash are not used; a hyphen with spaces stands in their place.
