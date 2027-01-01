# Load measurement

This is the first measurement of the deployed application under a small load. Its purpose is to have the tool, a script and a first number in place before real features appear; later measurements are added to the table at the end.

The tool is [k6](https://k6.io) 2.4.0. It is started through Docker, so nothing is installed on the computer.

## What is measured

The script [`load/first-measurement.js`](../load/first-measurement.js): five users at once for 30 seconds. Each of them asks for the list of languages (a request that reads the database), then for the health check, then waits a second and starts again.

Before the measurement the script sends waking requests: one for the health check and four for the list of languages. After any restart nothing in the application is warm yet, the database falls asleep after five minutes without queries, and the free plan, on which all runs so far were made, also stopped the server after 15 minutes without requests. These requests are not counted in the result, but their content is checked by the same rules as in the measurement: a wrong answer stops the run before the measurement begins. The time of the first request of each kind is reported apart, as the first requests of the run: they show a cold start when the application has just started or woken up. When the application runs but the database sleeps, the first health check wakes the database, because this address asks it too, and is slower than usual. Otherwise they show the usual speed.

## Limits

The run fails when a limit is broken.

| What | Limit | Where it comes from |
|---|---|---|
| Share of failed requests | below 1 % | A working value for the first measurement |
| Response time of 95 % of the requests | below 1 second | A working value. The Business Analysis block allows 2.5 seconds to show a page; a request to the server is only a part of that time |
| Checks of the content of the responses | all pass | A response with the right status and the wrong content is a failure too: the list of languages must be a list that is not empty, in which every language has a code and a name, and the health check must say `UP`. The exact languages are checked by the integration test of the list, not here |

## How to repeat

Docker must be running. In the root of the repository, in PowerShell:

```
docker run --rm -e ILP_BASE_URL=https://ilp-backend-7jv7.onrender.com -v "${PWD}\load:/scripts:ro" grafana/k6:2.4.0 run /scripts/first-measurement.js
```

On Linux or macOS the path is written as `"$PWD/load:/scripts:ro"`. The address of the application is passed in `ILP_BASE_URL`; the script holds no address of its own.

## Results

All measurements so far were made on the Render free plan (512 MB, 0.1 CPU) and the Neon free plan, both in Frankfurt. Since 01.01.2027 the server is on the plan `1c-2g` (2 GB, 1 CPU), which has not been measured yet. The requests are sent from a home computer in Vilnius, so the time includes the way through the internet and back.

The numbers are those of the measurement only: k6 prints them in the lines marked `scenario:readers`, and the waking requests are not in them.

Requests per second are the requests of the measurement divided by the 30 seconds set in the script. The real period is a little longer, because a round of requests that began before the 30 seconds were over is allowed to finish; a round takes a little over a second, so the number in the table is a few per cent too high. k6 prints a lower number of its own (8.3 for the measurement at 15:15, 1.6 for the one at 16:02, 1.1 for the one at 16:28), because it divides by the whole run together with the waking requests.

| Date | State of the application | Requests | Requests per second | Response time: median | Response time: 95 % | Failed requests | First requests of the run | Limits |
|---|---|---|---|---|---|---|---|---|
| 23.11.2026, 11:01 | commit `89e364d`, in use for several minutes | 250 | 8.3 | list of languages 99 ms, health check 96 ms | list of languages 216 ms, health check 195 ms | 0 of 250 | not counted apart yet | kept |
| 23.11.2026, 15:10 | commit `05ed763`, five minutes after its deployment went live | 156 | 5.2 | list of languages 76 ms, health check 75 ms | list of languages 11.3 s, health check 295 ms | 0 of 156 | not counted apart yet; the script woke the service with the health check only | broken: response time of the list of languages |
| 23.11.2026, 15:15 | the same commit, ten minutes after its deployment went live; the script with the waking requests | 264 | 8.8 | list of languages 66 ms, health check 65 ms | list of languages 158 ms, health check 108 ms | 0 of 264 | health check 87 ms, list of languages 84 ms: no slow first request in this run | kept |
| 23.11.2026, 16:02 | commit `f168faa`, 34 minutes after its deployment went live; no requests from our side since then | 254 | 8.5 | list of languages 76 ms, health check 76 ms | list of languages 258 ms, health check 197 ms | 0 of 254 | health check 1 min 58 s, list of languages 8.2 s | kept |
| 23.11.2026, 16:28 | 24 minutes after the end of the previous run; no requests from our side in between; commit `e8e8dac` was pushed in that time, and the moment its deployment went live was not looked up | 236 | 7.9 | list of languages 99 ms, health check 89 ms | list of languages 405 ms, health check 385 ms | 0 of 236 | health check 2 min 52 s, list of languages 8.9 s | kept |

## What the second measurement showed

Observed:

- In the measurement at 15:10 the first five requests for the list of languages, sent at once, took about 11.5 seconds each. All later requests of that run were as fast as usual.
- The list of events of the service on Render shows that the deployment of commit `05ed763` started at 15:02 and went live at 15:05, and that the next deployment started at 15:25; no other event stands between them in the list. So the measurement at 15:10 began five minutes after a new copy of the application had started.
- In the measurement at 15:15 the first requests of the run took 87 ms and 84 ms.

Assumed, not checked:

- That those five requests were the first ones to read the database in the new copy of the application. The script of that time woke the service with the health check only, but the request log of the platform was not read, so requests from elsewhere are not excluded.
- The cause of the 11.5 seconds. The likely one is a cold start: the code of the request ran for the first time, five requests at once shared the tenth of a processor that the free plan gives, and connections to the database were still being opened. None of these parts was measured apart.

What was done and what stays open:

- The script now sends the waking requests described above, so the measurement shows the usual speed, and the first requests of the run are reported apart.
- At that moment a single first request after a start and the first request after 15 minutes without requests had not been measured. The runs at 16:02 and 16:28 gave the first numbers of this kind; what state the service was in before them is an assumption, as written below.

## What the runs at 16:02 and 16:28 showed

Observed:

- At 16:02 the first request of the run, for the health check, was answered in 1 minute 58 seconds. The first request for the list of languages, sent alone right after it, took 8.2 seconds.
- At 16:28 the same two requests took 2 minutes 52 seconds and 8.9 seconds.
- In both runs three more requests for the list of languages followed, and then the measurement kept all limits. In the second run the responses were slower: 95 % within 405 ms against 258 ms.
- The list of events of the service on Render shows that the deployment of commit `f168faa` went live at 15:28. No requests were sent from our side between that moment and the first run, nor between the end of the first run at 16:04 and the second run.

Assumed, not checked:

- That in both cases the service had been stopped for lack of requests and that the long first answer is the time of its start. No event about a stop was looked up, and requests from elsewhere are not excluded. Before the second run a new deployment may have restarted the service instead. Render says that a free service needs [about a minute](https://render.com/docs/free) to start again; here it was two to three times as long.
- What the 8 to 9 seconds consist of: the same likely parts as in the second measurement, none measured apart.

What follows:

- If these were starts after a stop, whoever opens the application after a pause waits two to three minutes for the first answer and several seconds more for the first data from the database. This has been seen twice.
- The script used to wait 180 seconds for the first answer, and at 16:28 the answer came about 8 seconds before that limit. The script now waits up to 300 seconds.
- Whether to warm the application at start-up, and what to tell the users who will open it, is decided before the submission to the experts.

## The time of a sign-in and the parameters of Argon2id

A password is checked with Argon2id, which is slow on purpose: the slower one check is, the fewer passwords can be tried against a stolen hash. How slow it may be is decided on the platform itself. The limit is the working value of the [OWASP Password Storage Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html): the calculation of a hash takes less than a second. The parameters are the highest ones that keep this limit.

### What is measured

The script [`load/sign-in-time.js`](../load/sign-in-time.js): one visitor, one request after another. After the same waking requests as in the first script it asks five times for the list of languages and then signs in five times with an address nobody has registered, a new address each time.

Such a sign-in is refused, but the application checks a password for it exactly as for an existing account, so that the time of the answer does not tell whether the account exists. This is why the measurement needs no account on the platform.

The time of the password check is estimated as the median of the five sign-ins minus the median of the five simple requests: the way through the internet and back is in both and leaves the difference. A sign-in also makes a few more requests to the database than the list of languages, so the estimate is a little too high.

Each run leaves five rows in `core.failed_attempt`, which hold only hashes of the addresses and are removed by the clean-up after 24 hours, and five refusals in the log.

To repeat, with Docker running, in the root of the repository, in PowerShell:

```
docker run --rm -e ILP_BASE_URL=https://ilp-backend-7jv7.onrender.com -v "${PWD}\load:/scripts:ro" grafana/k6:2.4.0 run --quiet --log-output=stdout /scripts/sign-in-time.js
```

### Result

Render free plan (512 MB, 0.1 CPU) and Neon free plan, both in Frankfurt; the requests are sent from a home computer in Vilnius. The plan of the server has changed on 01.01.2027, and the measurement has not been repeated yet.

| Date | State of the application | Parameters | Simple requests | Failed sign-ins | Estimate of the password check |
|---|---|---|---|---|---|
| 08.12.2026, 15:40 | the deployed `develop`; the script woke the service, the waking request took 3 min 7 s | 19 MiB of memory, 2 iterations, 1 thread | 285, 109, 193, 95 and 103 ms; median 109 ms | 3793, 1004, 828, 872 and 801 ms; median 872 ms | 763 ms |

### What the measurement showed

The parameters stay as they are: 19 MiB of memory, two iterations, one thread. With them one check of a password takes about 0.8 seconds on the platform, which is under the limit.

The next step would be 32 MiB of memory with the same two iterations. The time of Argon2id grows in proportion to the memory, so the estimate for this step is 763 ms x 32768 / 19456, about 1.3 seconds: over the limit. By the fastest sign-in of the run (801 ms, 692 ms without the simple request) it is still about 1.2 seconds. So the step was not tried on the platform.

Observed:

- The first sign-in after the wake-up took 3.8 seconds, the second 1.0 second, the next three 0.8 to 0.9 seconds.

Assumed, not checked:

- That the first sign-in was slow because its code ran for the first time in a copy of the application that had just started. This was not measured apart.
- That the tenth of a processor of the free plan is the main reason why 19 MiB take 0.8 seconds. No other plan was measured.
- The run was made right after a wake-up. An application that has been in use for a long time was not measured; it may be a little faster.

What follows:

- When the plan or the platform changes, the measurement is repeated and the parameters are raised if the limit allows. They are the named settings `ilp.security.password-hash.*`, and a hash made with weaker parameters is replaced at the next sign-in of its owner, so a change needs no migration.
