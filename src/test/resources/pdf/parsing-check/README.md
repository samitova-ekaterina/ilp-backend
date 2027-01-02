# Parsing check files

Three PDF files made of real pages of three open textbooks of English. The parsing is checked on them: the reference result next to each file says what the parsing has to find in it.

The files are here for study only, as a part of a diploma project, and nothing is earned with them. Before the product is offered for money they are replaced.

## The files

| File | Pages | Reference result |
|---|---|---|
| `parsing-check.pdf` | 30 | `reference.json` |
| `parsing-check-marks.pdf` | 3 | `reference-marks.json` |
| `parsing-check-cut.pdf` | 28 | `reference-cut.json` |

Each file stays within the upload limit of 30 pages. The pages were chosen by hand so that the files hold twelve chosen exercises of different kinds together with their answer keys; qpdf joined them. Other content of these pages, such as examples and the end or the start of a neighbouring exercise, was left as it is. So the references list sixteen exercises: the twelve chosen ones and four neighbours that start on the same pages. In `parsing-check.pdf` a page of a book with a title comes after each answer key, as it does in the books, and the third book has two pages, so that its running title and page number are repeated.

`parsing-check-cut.pdf` is the same file without these two pages: pages cut out of books with nothing between them, as a user may upload them. It is kept to show what the parsing cannot know in such a file, and its reference says so line by line: a running line that no other page repeats stays in the text and is marked with `stays`, and an exercise that the parsing takes for a line of the answers before it is marked with `missed`.

A reference result names the file, its SHA-256 sum and its number of pages, so a test fails when a file is rebuilt in another way. It grows with the parsing: now it lists the running lines of the pages, which are not text of the exercises, and the exercises of the file with their numbers, titles, instructions, word banks, items, options, answers and pages. An instruction is the first paragraph under the heading of an exercise, or the text after the colon of the heading with the rest of its paragraph. The references were written from the pages themselves: the text was taken with `pdftotext` and compared with the pictures of the pages, not with the output of the parsing. The items, the options and the answers were typed from the pictures alone by someone who had not seen that output; a gap is given by three signs, however long it is printed. The kind of the answers, `answerKind`, was chosen by hand from the texts of the items and of the answers: a text written anew for an item, whole or not, is `sentence_per_item`.

Three fields name what the parsing cannot know. `alsoTaken` is what the book prints after the last item in the same font and at the same edge, so it is read as a part of that item. `itemsOfAnother` are the items of a neighbouring exercise whose start was cut out with its page: their numbers go on from the last item by chance. `answersNotMatched` says why the answers of an exercise stand in the file and still cannot be given to it.

## Sources and licences

| Book | Author | Published by | Licence | Pages of the book file |
|---|---|---|---|---|
| High-Intermediate Academic Grammar for ESL Students | Rebecca Al Haider | LibreTexts | CC BY 4.0 | 27-30, 33-34, 43-45, 55-58, 219, 223-225, 227-228 in `parsing-check.pdf` and in `parsing-check-cut.pdf` |
| ESL Grammar The Way You Like It | Don Bissonnette | LibreTexts | CC BY-NC 4.0 | 114, 151-152, 169, 186-187, 248-250 in `parsing-check.pdf`; the same without 114 in `parsing-check-cut.pdf`; 55, 108, 109 in `parsing-check-marks.pdf` |
| PDX Journeys: Studying and Living in the US, Low-Intermediate Novel and Textbook for University ESL Students | Amber Bliss Calderón | Portland State University Library, first published in 2016 | CC BY-NC 4.0 | 71, 80 in `parsing-check.pdf`; 80 in `parsing-check-cut.pdf` |

The page numbers are the numbers in the PDF files of the books, not the numbers printed on the pages. The pages of an answer key start with the page that has its title.

Some pages of the first book carry content under other licences, and the pages say so themselves: the sections about gerunds and about phrasal verbs are derived from the books of Don Bissonnette (CC BY-NC), the exercise "Correcting Errors" is derived from "Error Correction" by Nooshi Borhan (CC BY-NC), the reading "Coping Mechanisms" is by CommonLit (CC BY-NC-SA 2.0), and the video of the first exercise is by Psych2Go (CC BY); the video is only linked. Pages 1 and 3 of the two larger files also show two photos from Pexels, credited on the pages to RUN 4 FFWPU and to Monstera; they are under the licence of Pexels, which is not a Creative Commons licence. Each page keeps its own licence: the files are collections of unchanged pages, and no licence is given to a file as a whole. All of these licences allow use that earns nothing, which is the only use here.

The pages were not changed: they were only taken out of the books and joined.

## How the files were assembled

qpdf 12.3.2, in the folder with the three books:

```
qpdf --deterministic-id --empty --pages "Rebecca Al Haider.pdf" 27-30,33-34,43-45,55-58,219,223-225,227-228 "ESL Grammar The Way You Like It (Bissonnette).pdf" 114,151-152,169,186-187,248-250 "PDX Journeys_ Studying and Living in the US Low-Intermediate Nov.pdf" 71,80 -- parsing-check.pdf
qpdf --deterministic-id --empty --pages "ESL Grammar The Way You Like It (Bissonnette).pdf" 55,108,109 -- parsing-check-marks.pdf
qpdf --deterministic-id --empty --pages "Rebecca Al Haider.pdf" 27-30,33-34,43-45,55-58,219,223-225,227-228 "ESL Grammar The Way You Like It (Bissonnette).pdf" 151-152,169,186-187,248-250 "PDX Journeys_ Studying and Living in the US Low-Intermediate Nov.pdf" 80 -- parsing-check-cut.pdf
```

With `--deterministic-id` the same command gives the same bytes again.
