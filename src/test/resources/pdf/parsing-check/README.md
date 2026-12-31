# Parsing check files

Two PDF files made of real pages of three open textbooks of English. The parsing is checked on them: the reference result next to each file says what the parsing has to find in it.

The files are here for study only, as a part of a diploma project, and nothing is earned with them. Before the product is offered for money they are replaced.

## The files

| File | Pages | Reference result |
|---|---|---|
| `parsing-check.pdf` | 28 | `reference.json` |
| `parsing-check-marks.pdf` | 3 | `reference-marks.json` |

Each file stays within the upload limit of 30 pages. The pages were chosen by hand so that the files hold twelve exercises of different kinds together with their answer keys; qpdf joined them. Other content of these pages, such as examples and the end or the start of a neighbouring exercise, was left as it is.

A reference result names the file, its SHA-256 sum and its number of pages, so a test fails when a file is rebuilt in another way. It grows with the parsing: now it lists the exercises of the file with their numbers, titles and pages.

## Sources and licences

| Book | Author | Published by | Licence | Pages of the book file |
|---|---|---|---|---|
| High-Intermediate Academic Grammar for ESL Students | Rebecca Al Haider | LibreTexts | CC BY 4.0 | 27-30, 33-34, 43-45, 55-58, 219, 223-225, 227-228 |
| ESL Grammar The Way You Like It | Don Bissonnette | LibreTexts | CC BY-NC 4.0 | 151-152, 169, 186-187, 248-250 in `parsing-check.pdf`; 55, 108, 109 in `parsing-check-marks.pdf` |
| PDX Journeys: Studying and Living in the US, Low-Intermediate Novel and Textbook for University ESL Students | Amber Bliss Calderón | Portland State University Library, 2016 | CC BY-NC 4.0 | 80 |

The page numbers are the numbers in the PDF files of the books, not the numbers printed on the pages. The pages of an answer key start with the page that has its title.

Some pages of the first book carry content under other licences, and the pages say so themselves: the sections about gerunds and about phrasal verbs are derived from the books of Don Bissonnette (CC BY-NC), the exercise "Correcting Errors" is derived from "Error Correction" by Nooshi Borhan (CC BY-NC), the reading "Coping Mechanisms" is by CommonLit (CC BY-NC-SA 2.0), and the video of the first exercise is by Psych2Go (CC BY); the video is only linked. Because of the reading, `parsing-check.pdf` as a whole is shared on the terms of CC BY-NC-SA. `parsing-check-marks.pdf` is shared on the terms of CC BY-NC 4.0.

The pages were not changed: they were only taken out of the books and joined.

## How the files were assembled

qpdf 12.3.2, in the folder with the three books:

```
qpdf --deterministic-id --empty --pages "Rebecca Al Haider.pdf" 27-30,33-34,43-45,55-58,219,223-225,227-228 "ESL Grammar The Way You Like It (Bissonnette).pdf" 151-152,169,186-187,248-250 "PDX Journeys_ Studying and Living in the US Low-Intermediate Nov.pdf" 80 -- parsing-check.pdf
qpdf --deterministic-id --empty --pages "ESL Grammar The Way You Like It (Bissonnette).pdf" 55,108,109 -- parsing-check-marks.pdf
```

With `--deterministic-id` the same command gives the same bytes again.
