# Checks of the libraries

Every library the application is shipped with is checked in two ways. Both checks run on every push to a pull request and to `develop` that changes more than `.md` files; the licence check also runs locally as a part of `./gradlew check`.

## Licences

`./gradlew checkLicense` builds the report of the licences of all libraries on the runtime classpath and compares it with the list in [`config/allowed-licenses.json`](../config/allowed-licenses.json). A library with a licence that is not on the list fails the build. The report is written to `build/reports/dependency-license/index.html`.

The list follows one rule with three groups:

| Group | Licences | Rule |
|---|---|---|
| Permissive | Apache 2.0, MIT, MIT-0, BSD, ISC | Allowed |
| Weak copyleft and FSL | EPL, LGPL, MPL, FSL | Allowed only as a ready-made library: its code is not changed and not copied into the project |
| Strong copyleft | GPL, AGPL | Not allowed |

No paid library is used. A new licence is added to the list only after it is placed in one of the groups. MIT-0 is the MIT licence without the duty to repeat its text; it came with `reactive-streams`, a library the client of the file storage needs.

## Known vulnerabilities

The workflow builds the application file and scans the libraries packed inside it with Trivy. A vulnerability of the critical level fails the run. The run also fails when Trivy reads fewer than 50 libraries: this means that it did not look inside the application file. The log of the run says how many libraries it read and names each critical vulnerability with the library, its version and the version that fixes it. The version of Trivy is fixed in `.github/workflows/checks.yml`.

## Data taken from outside

The project keeps one data file that was not written for it: [`src/main/resources/passwords/leaked-passwords-sha256.txt`](../src/main/resources/passwords/leaked-passwords-sha256.txt), the list of frequent leaked passwords a new password is compared with.

| | |
|---|---|
| What it holds | 11 157 SHA-256 hashes, one per line, in lower-case hex. No password lies in the repository |
| Where the passwords come from | Two lists of the collection [SecLists](https://github.com/danielmiessler/SecLists) (MIT licence), folder `Passwords/Common-Credentials`: `100k-most-used-passwords-NCSC.txt`, the 100 000 most frequent passwords of Have I Been Pwned as published by the National Cyber Security Centre of the United Kingdom, and `xato-net-10-million-passwords-1000000.txt`, the most frequent million of the set that its author, Mark Burnett, released to the public domain |
| What was taken | Only the passwords of 15 characters and longer, because a shorter password is refused by its length alone: 331 of the first list and 10 908 of the second, 11 157 without repetitions |
| When | The lists were read on 4 December 2026 |
| How the file was made | Each password, as bytes in UTF-8, was hashed with SHA-256, and the hashes were sorted |

The hashes have no salt on purpose. They protect nothing secret: the passwords behind them are public. They only keep thousands of plain passwords, some of them rude, out of the repository. Passwords of users are stored in another way, as Argon2id hashes, see [`database/roles-and-access.md`](database/roles-and-access.md).

The file is the check that always works. The second check asks the service Have I Been Pwned, which knows far more passwords; when the service does not answer in time, the password is checked by the file alone. The service is asked by its own rule: with the first five characters of a SHA-1 hash of the password. That hash is not stored anywhere and protects nothing; it is only the key the service keeps its list under.
