# API conventions

These rules apply to every request the server accepts. They are checked in code review; the error format is produced by one handler, `GlobalExceptionHandler`.

## Addresses

- Every address starts with `/api/v1`.
- A resource is named by a plural noun in lower case; words are joined by a hyphen: `/api/v1/languages`, `/api/v1/learning-links`.
- One item is addressed by its public code: `/api/v1/groups/Q4TZ8HN2CW`, see [Keys](database/architecture-decisions.md#keys).
- An action that is not one of the five methods below is named by a noun: signing in is `POST /api/v1/sessions`, confirming an e-mail address is `POST /api/v1/email-confirmations`.
- The code of an invitation and the value from a letter go in the body of a request, not in the address. An address reaches server logs, the browser history and the `Referer` header. In the link of an invitation the code stands after `#`, which a browser does not send to a server. Such a request uses `POST` even when it creates no item: the preview of an invitation is `POST /api/v1/invitation-previews`.

## Methods

| Method | Meaning |
|---|---|
| `GET` | Reads; changes nothing |
| `POST` | Creates; also carries a value that must not stand in the address, see "Addresses" |
| `PUT` | Replaces an item as a whole |
| `PATCH` | Changes a part of an item |
| `DELETE` | Deletes |

## Status codes

| Code | When |
|---|---|
| 200 | Read or changed successfully |
| 201 | Created; the `Location` header holds the address of the new item |
| 204 | Done, there is nothing to return |
| 400 | The input did not pass validation or the request cannot be read |
| 401 | The user is not signed in or the session has ended |
| 403 | The role of the user has no right to do this, or a changing request came without the anti-forgery token |
| 404 | There is no such address or item. Only a signed-in user gets this answer, see "Sign-in and access" |
| 406 | The client does not take JSON: the header `Accept` names other types only. An address that changes something gives this answer before the change, also when JSON has the weight of zero there |
| 409 | The request contradicts the current state |
| 413 | The sent file, or the form it is sent in, is larger than allowed |
| 415 | The type of the sent data is not supported, or the sent file cannot be read as a PDF |
| 429 | Too many attempts in a row; the `Retry-After` header holds the number of seconds to wait |
| 500 | An unexpected error on the server |

An error is never returned with the code 200.

## Data

- Requests and responses are JSON. The exception is a request with a file, such as `POST /api/v1/materials`: it is a form of the type `multipart/form-data`, and its answer is JSON.
- JSON is always sent in UTF-8, as its standard asks. An encoding or another parameter named for JSON in the header `Accept` does not change the answer: the class `AnswerTypes` passes it over. Who refuses JSON in another encoding only, with the weight of zero, and takes JSON by another part of the header, such as `*/*`, gets it in UTF-8.
- Field names are written in camel case: `createdAt`.
- Dates and times are strings in the ISO 8601 format, in UTC: `2026-11-21T12:00:00Z`.
- A long list is returned in pages: `?page=0&size=20&sort=createdAt,desc`. Reference lists, such as languages, are short and are returned as a whole.
- The answer with a page has two fields: `content` with the rows and `page` with the size of a page, its number from 0, the number of all rows (`totalElements`) and the number of pages (`totalPages`). A page holds 20 rows unless `size` says otherwise, and never more than 100. A `page` that is negative, no whole number or over 2147483647 is read as 0. A `size` from 101 to 2147483647 is read as 100, and any other `size` that is not from 1 to 100 is read as 20. Of one given twice the first value is read, and a page after the last one is empty. The class `PageRequests` reads the two parameters, and of the settings `spring.data.web.pageable.*` it uses the usual and the largest size alone. A controller takes no `Pageable` and no `Sort` of Spring, which would also read `sort` and decode its value a second time; a rule of `ArchitectureTest` keeps that.
- An address that reads its query answers 400 `common.bad-request` when the server or its firewall refuses to read the parameters, for example for a lone `%` typed into the address, for more than 1000 parameters, for a parameter without a name or for a control character in the name of one. The text of the refusal, which may hold what was typed, is not written to the log. An address with a character that the server itself does not take, such as `|`, gets the 400 of the server without the common body. Neither such an address nor a cookie that the server refuses is written to the log.
- A form in the body of `PUT`, `PATCH` or `DELETE` is not read: no address takes one, and the filter of Spring that reads it is switched off (`spring.mvc.formcontent.filter.enabled`). With it a form that cannot be decoded was answered 500 before any check, also to a visitor. Such a request is now answered as any other: 403 `auth.csrf` without the anti-forgery token, 401 for a visitor with the token at a closed address, and 415 `common.unsupported-media-type` where a signed-in user sends it to an address that expects a JSON body. A form in the body of `POST` is still read by the server, and a broken one that comes with the token is answered 400 `common.bad-request`.
- A list names the orders it accepts and refuses any other value of `sort` with 400, the field `sort` and the reason `unknown`. The list of materials, `GET /api/v1/materials`, is ordered by the level alone: `sort=level,asc`, which is the same as no `sort`, or `sort=level,desc`. The two values are taken letter for letter: `level` alone, another case of the letters and a `sort` given twice are refused. An encoded percent sign, `%25`, is a character of the value like any other. Inside a level the material uploaded last comes first, and materials without a level come last in both directions.
- The list of materials and the numbers of materials by the level, `GET /api/v1/material-level-counts`, take the parameter `audience` with the words of an upload, `students` or `self`. Without it they give the materials for both. Any other value, also a parameter given twice, is answered 400 with the field `audience` and the reason `unknown`.
- A material that is still processed is read with the header `Retry-After`: the number of seconds after which the front end asks again. The number is a setting of the server. A reading answered without the header says that the processing has ended.
- A response always holds all its fields: a field without a value is sent as `null`, not left out. The generated description of the API therefore marks every field of a response as required. The error body is the exception: its fields `instance`, `errors`, `pendingFlagCount`, `readyExerciseCount` and `exercises` are not always sent. A field that may be `null` and has a schema of its own, such as the invitation of a group, is described as that schema or `null` (`anyOf`).
- A value of a request is of the kind that the description of the API names: a text, a number or `true` and `false`. A value of another kind, such as `2` for `true` or `1` for `"1"`, is not turned into the right one. The body is answered 400 as one that cannot be read.

## Request number

- The server gives every request a number and returns it in the `X-Request-Id` header of every response, successful or not.
- The number is always created by the server; a value sent by the client in this header is ignored.
- Every log line written while the request is processed carries this number.

## Sign-in and access

- Every address requires sign-in, except the open ones. They are listed in one place, the class `OpenAddresses`: the health check, the build information, the description of the API with its page, the reference lists the registration form needs (languages, countries and the current policy version), the registration, `POST /api/v1/users`, the sign-in, `POST /api/v1/sessions`, the confirmation of an e-mail address by the value from a letter, `POST /api/v1/email-confirmations`, the request for a letter to change a forgotten password, `POST /api/v1/password-reset-letters`, and the new password by the value from that letter, `POST /api/v1/password-resets`. The metrics are open only on a developer's computer.
- A visitor who is not signed in gets the answer 401 at every other address, also at one that does not exist: the answer does not tell which addresses exist.
- Only a teacher may use the groups of a teacher: `/api/v1/groups` and the addresses under it. The exception is `/api/v1/groups/{id}/membership`, by which a learner leaves a group. The paths are listed in one place, the class `TeacherAddresses`. A signed-in user without the role of a teacher gets 403 there, with any method.
- Only a learner may use the attempts: `/api/v1/attempts` and the addresses under it. They are listed in the class `LearnerAddresses`. A user who only teaches gets 403 there, with any method. An account with both roles may use both lists.
- An upload of a material says whom it is for in the field `audience`: `students`, only for a user who teaches, or `self`, only for a user who learns. Without the field it is `self`. The upload gives no role: the user switches on "I teach" or "I learn" in the settings first. A role that does not fit is answered 403 before the file is looked at.
- A teacher who asks for a group of another teacher gets 404, as for a group that does not exist. The attempt is written to the log, and the answer does not tell which groups exist.
- A user reads only the own materials with the reports of their parsing, their flagged places and their exercises, and the list and the numbers by the level hold only the own materials that are not archived. A material of another user is answered 404 with the name `material.not-found`, as a material that does not exist or is archived. The attempt is written to the log, and the answer does not tell which materials exist. A value that reaches the application and cannot be the public code of a row is answered the same way. One exercise and one flag are found by their own values, and an attempt on those of another user is not written to the log yet: what is not in the last completed run of an own parsed material is answered 404 with `exercise.not-found` or `flag.not-found`, whatever the cause. Some values do not reach it: the firewall of Spring Security answers 400 to a value with the zero character, a semicolon or an encoded slash, as at every address.
- A learner gets one task at a time. `POST /api/v1/attempts` gives the next one, `GET /api/v1/attempts/current` shows the open one again, for example after the page is loaded anew. The answer never holds the right answers of the gaps: only a part that is an example comes with its value. The words of the bank come all together, in the order of the document. A `GET` changes nothing even when the task cannot be answered any more: the attempt is answered 404. The next `POST` looks at the task again. If it still cannot be answered, the attempt is closed and the next task is given. If the author has shown the task again meanwhile, the attempt stays open, and the `POST` is answered 409. When no task is left, `POST` is answered 204.
- The request for a letter to change a forgotten password is answered 204 for any address: the answer does not tell whether the address has an account. It is answered 204 also at the moment the application stops; the letter is then not written, the log says so, and the user asks again.
- A sign-in is counted before its password is looked at, also one with a password longer than any accepted: such a password is answered as invalid input without the slow check, and during a pause a sign-in for the address is answered 429 whatever the length of its password.
- Codes of invitations get no limit by the network address of the client, only the pauses for the account. A code has 8 characters of 31 kinds, about 39.6 bits. With 1,000 working invitations, a 1 % chance of a hit takes about 8.5 million guesses. A guessed code gives only a membership. The new learner sees the name of the group, its language and the name of the teacher. The teacher sees the new learner among the members and can remove them.
- A new password ends sessions. Set by the value from a letter, it ends every session of the user; changed in the settings, it ends every session except the one of the request. A correction of the address in the settings ends the other sessions the same way. A session is let in only while the account has the password and the e-mail address the session was begun with: one that has outlived a change of either, such as a session begun by a sign-in that was still being checked during the change, gets 401 at its next request and is closed. A session whose roles have fallen behind those of the account gets them at its next request. The switches "I teach" and "I learn" and joining a group end no session: the new role is seen on every device at its next request.
- A change in the settings (the profile, the password, the address, the switches "I teach" and "I learn", the answer about statistics) is saved only while the account has the password and the e-mail address the session of the request was let in by. The creation of a group and joining a group are saved under the same condition. Both may save the name to the account, and joining gives the role of a learner. A request whose session a new password or a corrected address has just left behind is answered 401 and changes nothing, also when it passed the check of the session a moment before that change. The code sent with a refused joining stays counted.
- A changing request (`POST`, `PUT`, `PATCH`, `DELETE`) carries the anti-forgery token. The server gives the token in the cookie `XSRF-TOKEN` with its first answer; the front end returns the value of the cookie in the header `X-XSRF-TOKEN`. A reading request needs no token.

| Code | Name of the error | When |
|---|---|---|
| 401 | `auth.unauthenticated` | The user is not signed in or the session has ended |
| 401 | `auth.invalid-credentials` | A sign-in with a wrong e-mail address or a wrong password: one answer for both, so it does not tell whether the address has an account |
| 403 | `auth.forbidden` | The role of the user does not allow the action. Also the answer to a user from the 14-17 age group who switches on "I teach", and to an upload for `students` by a user who does not teach or for `self` by one who does not learn |
| 403 | `auth.csrf` | A changing request has no anti-forgery token, or the token is wrong |

The generated description of the API shows these rules as well: the answers 401 and 403 at every address outside the open list and the token header at every changing request. They are added in the class `ApiDescriptionCustomizer`.

## Errors

Every error has the same body, in the format of RFC 9457 (Problem Details for HTTP APIs), with the content type `application/problem+json`:

```json
{
  "title": "Not Found",
  "status": 404,
  "detail": "The requested address does not exist.",
  "instance": "/api/v1/nothing",
  "code": "common.not-found",
  "requestId": "d02b0360-f645-4e34-8808-b8d091ecf263"
}
```

| Field | Meaning |
|---|---|
| `title`, `status`, `detail`, `instance` | The standard fields of RFC 9457. The field `type` is not sent: by the standard this means a general error without a description page of its own |
| `code` | The permanent name of the error. The front end uses it to show a message in the language of the user; the server does not translate messages |
| `requestId` | The number of the request, the same as in the `X-Request-Id` header. A user can quote it when reporting a problem |
| `errors` | Only when the input is invalid: the list of form fields or request parameters to correct. Each item holds `field`, the name of the field or parameter, and `code`, the permanent name of the reason, such as `not-blank`, `email`, `min`, `type-mismatch`, `missing`, `empty` (a file without content), `unknown` (a word that is not in its list), `duplicate` (a value given twice), `not-in-bank` (an answer that is not in the word bank of the exercise), `invalid` (a part that breaks the schema of its type) or `assert-true` (a confirmation that is not given). A field inside a list is named with its place: `parts[0].key`. The entered value is never returned |
| `pendingFlagCount`, `readyExerciseCount` | Only in `material.places-not-checked`: how many flagged places are left to check and how many exercises are ready. The screen offers to approve the ready ones |
| `exercises` | Only in `exercise.body-invalid`: the public codes of the damaged exercises |

A form is answered once: the faults of the form itself (a field that is not filled in, an address that does not look like an e-mail address) and the rules of the application it breaks come in one list. A field that is not filled in is named only as such. A body that cannot be read as the form at all, for example with letters where a number is expected, is answered without the list. A text of JSON with the zero character, which the database cannot store, is answered the same way; in a form with a file it depends on the field: a level, a language or an `audience` with it is `unknown`, a confirmation with it is not given and is answered with `assert-true`, and out of the name of the file it is taken away. A form with a file that was cut off on its way is answered without the list too. A disk of the server that cannot take the file is a failure of the server, 500. When the field `file` comes as a text and not as a file, the list holds only `file` with `type-mismatch`: the other fields are not checked.

A correction of the answers of a task is answered in two steps. The form alone is checked first: no parts, a part without an id or named twice, an empty key, an answer without a visible character, more than 200 parts or more than 100 answers of a part. What needs the task is checked under the lock of its material: an unknown part, an answer outside the word bank or given twice, a part left without an answer, and the schema. An answer outside the bank that is longer than 300 characters has the reason `size`. Each step names all its faults together. Only a request with more than 200 parts is refused at once, without a look at the parts.

Another form is answered in steps on purpose: the new password by a value from a letter, `POST /api/v1/password-resets`. Its address is open to everyone, so the rules of the password, which may ask an outside service, are checked only when the value opens a link; until then the answer names the value alone.

A refusal by a rule of the application has a name of its own:

| Code | Name of the error | When |
|---|---|---|
| 409 | `user.email-taken` | A registration, or a correction of the own address in the settings, with an e-mail address that already has an account. After a registration the owner of the address gets a letter about the attempt |
| 409 | `user.email-already-confirmed` | A request for one more confirmation letter when the e-mail address is already confirmed, also when it was confirmed while the request was being answered. A correction of the address in the settings when the address is confirmed before the correction is saved; an address confirmed after that ends the correction as a success, without a letter |
| 409 | `material.not-parsed` | A request for the report of parsing, the flagged places or the exercises of a material, or its approval, while the material is still processed, or when its parsing failed or found no text. Only the owner gets it: a material of another user is answered 404 whatever its state |
| 409 | `material.places-not-checked` | An approval of all exercises of a material while a flagged place is not checked, also when no exercise is ready. The mode `ready` approves the exercises without such places |
| 409 | `material.nothing-to-approve` | An approval when no exercise is ready: all are approved, excluded, without a type or, in the mode `ready`, have places to check. Also the second of two approvals at once in one mode. After an approval in the mode `ready` that left places to check, an approval in the mode `all` is answered `material.places-not-checked` |
| 409 | `exercise.body-invalid` | An approval when a ready exercise has no task, or a task or the shared part of it breaks the schema of its type. None of the exercises is approved, and every damaged one is named |
| 409 | `flag.closed` | A confirmation of a flagged place that is confirmed or corrected already, also when another request has just done it |
| 409 | `flag.not-confirmable` | A confirmation of a place that does not have the action `confirm`: a task has no answer in the key, or the type of the exercise is not recognised |
| 409 | `exercise.not-correctable` | A correction of the answers of an exercise without a type, or of a type other than a gap with a word bank: the other types have no rule of correction yet |
| 409 | `practice.attempt-already-open` | A request for the next task while the open one can still be answered. Also the second of two requests at once that both try to give a task. Two requests that only close the last task are both answered 204 |
| 409 | `auth.link-expired` | The value from a letter belongs to a link whose time has passed. A new letter gives a new link |
| 409 | `auth.link-used` | The value from a letter belongs to a link that was already used or that a newer letter has replaced |
| 409 | `invitation.revoked` | The code belongs to an invitation the teacher has revoked, also when its time has passed as well |
| 409 | `invitation.expired` | The code belongs to an invitation whose time has passed. The teacher can give a new one |
| 409 | `invitation.own-group` | The teacher of a group sends the code of its own invitation: a teacher cannot join the own group |
| 413 | `material.file-too-large` | The file of an upload is larger than the limit. Also the answer to a form that is too large without its file, or has too many fields |
| 415 | `material.unreadable-file` | The file of an upload is not a PDF, is damaged or is built to hold the server: a page asks for more work than any page of a book, or the check of the file takes longer than half a minute. A file is known by its content, not by its name or by the type the browser sends |
| 400 | `material.password-protected` | The file of an upload opens only with a password or a certificate |
| 400 | `material.extraction-not-allowed` | The owner of the file forbids taking its text |
| 400 | `material.too-many-pages` | The file has more pages than the limit |
| 400 | `material.no-text-layer` | No page of the file has text that can be read, as in a scan. A text on a layer that is turned off does not count. A file with text on some of its pages is accepted |
| 404 | `material.not-found` | The user has no such material: it does not exist, is archived or belongs to another user. One answer stands for all three |
| 404 | `exercise.not-found` | The user has no such exercise, or the exercise has no task of this number. An exercise of another user, of an archived material, of an earlier run of parsing and of a material parsed anew is answered the same way |
| 404 | `flag.not-found` | The user has no such flag, by the same rule |
| 404 | `practice.attempt-not-found` | The user has no open attempt, or its task cannot be answered any more: its exercise is excluded, archived or in an archived material, its material was parsed anew, its learning link has ended, or a correction has left it without a gap to fill |
| 429 | `auth.too-many-attempts` | Too many attempts in a row for one e-mail address: failed sign-ins, registrations with a taken address, requests for a letter, wrong current passwords in the settings or codes of invitations without joining. The `Retry-After` header holds the number of seconds until the next attempt is accepted |

A file with several faults is answered with the first of them. The size is checked first, while the server takes the request: then the fields are not checked at all, and a form that is too large is refused even when one of them is wrong. After it the form is checked, and then the file, in this order: whether the file opens, the right to take its text, the number of pages, the text.

A value that stands in no link is answered as invalid input: the field `value` with the reason `unknown`; a code that belongs to no invitation, the same way under the field `code`. A wrong current password in the settings is answered the same way, not as 401: the field `currentPassword` with the reason `incorrect`.

The names of errors are kept in one place, the enum `ErrorCode`. The response never contains a stack trace, a class name or the text of a database query: these go to the log only.

The generated description of the API shows both rules for every operation: the `X-Request-Id` header on every response and the error body as the `default` response, which stands for every status without a description of its own. They are added in one place, the class `ApiDescriptionCustomizer`, so a new address gets them without any extra code.

Every address names its own refusals in the annotation `@Refuses`, such as `@Refuses({ErrorCode.NOT_FOUND})`. An address without them has `@Refuses({})`. `ApiDescriptionCustomizer` writes each of them under its status, with the name and the text from `ErrorCode`. The common 401 and 403 are not named there: the class adds them itself, and it adds 406 to an address that names the type of its answer in `produces`. A `429` answer also describes the `Retry-After` header. A test fails when an address has no `@Refuses` or names a common refusal in it.

## Descriptions

Every address has a summary and a description. The summary is a label in the imperative without a full stop, at most 60 characters: "Join a group".

The description begins with what the address does and does not repeat the summary. Then it names only what the client sees: a role that changes, a letter that goes out, a name that is saved, a condition before the call.

A description has at most 60 words, a sentence at most 20.

Every response is described. A success says what comes back or what happened. A refusal stands under its own code with the name and the text from `ErrorCode`, as the answers 401 and 403 do.

Every parameter is described. A field is described only when it may be refused or its name leaves its meaning, format or unit unclear. The description of a success, a parameter or a field is one sentence.

In these texts, parts of a sentence are joined by words, not by a colon or a semicolon. Only a refusal has a colon, between its name and its text.

The one who works with the application is "the user"; the roles are "learner" and "teacher". The words "person", "people", "This method", "This class", "This endpoint", "e.g." and "i.e." are not used; "personal" is allowed.

`@Operation` holds the summary and the description, `@ApiResponse` a success, `@Parameter` a parameter and `@Schema` a field.

The test `ApiDescriptionIT` checks all of these rules that a program can check. Whether a text names only what the client sees, or a field needs a description, is checked in code review.

The descriptions of classes and methods in the code follow [the code conventions](code-conventions.md).
