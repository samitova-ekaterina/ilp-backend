## How to start the application on a computer

The file [`docker-compose.yml`](docker-compose.yml) starts the database, the server and the site with one command. Only Git and Docker with Docker Compose are needed, for example Docker Desktop; Java, Node.js and PostgreSQL do not have to be installed: the server is a ready image, and the site is built inside Docker. The commands are run in the root of the repository. Each `docker compose` command names the file, the set, the settings and the profile itself, so a variable of another Compose project in the same window, such as `COMPOSE_FILE`, `COMPOSE_PROJECT_NAME` or `COMPOSE_PROFILES`, does not lead it to another set or to more services. `--profile none` means the usual set: no service has this profile.

1. Once, before the first start or after an update from a version without the site, put the front end next to this repository; Compose builds the site from its folder:

   ```
   git clone https://github.com/samitova-ekaterina/ilp-frontend.git ../ilp-frontend
   ```

   When it lies in another place, `ILP_FRONTEND_FOLDER` in `.env` names it.

2. Only before the first start, copy the sample of the settings and write passwords of your own, of letters and digits, into the new file `.env`. Git ignores this file. The commands leave a file `.env` that is there already as it is: without its passwords the server cannot enter the old database. After an update of the repository compare it with `.env.example` and add the lines that it does not have.

   In Git Bash, Linux and macOS:

   ```
   test -e .env || cp .env.example .env
   ```

   In PowerShell:

   ```
   if (-not (Test-Path .env)) { Copy-Item .env.example .env }
   ```

3. Take the images: PostgreSQL and the server of the newest version of `develop` that runs on Render:

   ```
   docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none pull
   ```

4. Start the set. The first start also builds the site, which takes a few minutes:

   ```
   docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none up -d
   ```

[`http://localhost:8081`](http://localhost:8081) opens the application; until the server is ready, it shows a message to try again in a minute. In about half a minute [`http://localhost:8080/actuator/health`](http://localhost:8080/actuator/health) answers `UP`, and [`http://localhost:8080/swagger-ui.html`](http://localhost:8080/swagger-ui.html) shows the description of the API. At the first start PostgreSQL creates the accounts and the database from [`local/database-accounts.sql`](local/database-accounts.sql), and the server applies the migrations.

| To do | Command |
|---|---|
| Start the set again, with the data and the settings as they were | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none up -d` |
| Read the log of the server | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none logs server` |
| Start the database and the server without the site, for work on the front end with `npm run dev`; the folder of the front end is not needed | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none up -d database server` |
| Build the site again after its code has changed, also after `git pull` in the folder of the front end; `up -d` alone starts the site that was built before | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none up -d --build` |
| Start the set together with the search in the log | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile log-search up -d` |
| Stop the set together with the search in the log, and keep the data | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile log-search down` |
| Stop the set together with the search in the log, and erase all data: the three volumes named below and the two of the search | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile log-search down --volumes` |
| Stop the set and keep the data | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none down` |
| See the volumes of the set | `docker volume ls --filter label=com.docker.compose.project=ilp` |
| Stop the set and erase the database, the uploaded files and the log of the server: the volumes `ilp_database`, `ilp_files` and `ilp_logs`, nothing else | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none down --volumes` |
| Run the server built from the code of this folder; the build needs a JDK 25 | `./gradlew bootJar`, then `docker build --tag ilp-backend:mine .`, then `ILP_SERVER_IMAGE=ilp-backend:mine` in `.env` and `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none up -d` |

- **Examples.** The set starts without users. With `ILP_LIQUIBASE_CONTEXTS=test` in `.env` the first start also adds the invented users, materials and lessons of the test data. This is chosen before the first start: the examples cannot be added to a database that was created without them, the server then stops with an error, and they are removed only together with all the data.
- **Data.** The database lies in the volume `ilp_database`, the uploaded files in the volume `ilp_files` and the log of the server in the volume `ilp_logs`; all three stay when the containers are removed or replaced.
- **Passwords.** They are set at the first start. After a change of `LIQUIBASE_COMMAND_PASSWORD` or `ILP_APP_PASSWORD` in `.env` the server cannot enter the old database and stops, and a new `ILP_DB_ADMIN_PASSWORD` has no effect on it, so the data is erased first.
- **An interrupted first start.** When the first start was broken off before the accounts were created, Compose says that the database is unhealthy. Erase the data and start again.
- **Settings of the computer.** A variable with the same name that is set in the system, for example `ILP_APP_PASSWORD`, is used instead of the line in `.env`.
- **Ports.** The server and the site answer only on this computer. When the port 8080 or 8081 is taken, `ILP_SERVER_PORT` or `ILP_SITE_PORT` in `.env` names another one; before the next start run `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none down`, otherwise Docker may start the container without its network. The database has no port outside the set; `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none exec database psql -U postgres -d ilp` opens it.
- **Letters** are not sent: the set has no key of the mail service. Instead of a letter the server writes a warning to its log.
- **The search in the log.** With `--profile log-search` Elasticsearch, Kibana and Filebeat start too; together they may take up to 3.3 GB of memory. The first start also downloads their images; after that the command ends when Kibana answers, in a minute or two. Kibana opens at [`http://localhost:5601`](http://localhost:5601), only on this computer and without a sign-in: it holds nothing but the log of the server. Its saved search [`A request by its number`](http://localhost:5601/app/discover#/view/request-by-number) shows what the server wrote about its requests, and with a number in place of the star, about one of them. When the port is taken, `ILP_KIBANA_PORT` in `.env` names another one, and both addresses change with it. Once the search has been started, stop the set and erase its data with `--profile log-search` too: without it the containers of the search stay, and `ilp_logs` is not erased while they hold it, even stopped. What the search has gathered lies in two volumes of its own, `ilp_log-search` and `ilp_log-position`. How to find a request by its number, see [the search in the log](docs/pipeline.md#the-search-in-the-log-of-the-server).
- **An older image of the server.** The server writes its log also into the volume `ilp_logs`. With an image made before this volume was added the server works, but it cannot write there, and the search finds nothing: take the images anew with step 3, or build an image of your own again as the last row of the table says, and then start the set. Step 3 takes the version that runs on Render: after [a return](docs/pipeline.md#the-return-to-an-earlier-version) to `v0.1.0` it takes such an old image too; then name another one in `ILP_SERVER_IMAGE`: the image of a later commit in the registry, `ghcr.io/samitova-ekaterina/ilp-backend:<the commit, all 40 characters>`, or one of your own.
- **The site** and the API have one address: requests that start with `/api/` go on to the server. The pages open also while the server is still starting. How the image is made, see [its repository](https://github.com/samitova-ekaterina/ilp-frontend#the-image-of-the-site).
- **The site cannot be built**, for example because its folder is missing. Compose then stops before it starts anything. For a missing folder the message can, depending on the version of Compose, speak of `additional privileges requested`. The table above has the command that starts the database and the server without the site.

In every run that checks the code the pipeline starts the database and the server of this set and asks one request, see [the pipeline](docs/pipeline.md).

- [`Dockerfile`](Dockerfile) builds the image from the application file in `build/libs`, so on a computer `./gradlew bootJar` comes first: the first stage splits the file into the layers of Spring Boot, the second holds only Java 25 and those layers and runs as an ordinary user.
With the kind `s3` the application does not start while one of the other five values is empty, and the error names every empty one. On the computer of a developer none of the six is needed. When the application is started with Java, files lie in the folder `ilp-files` among the temporary files, and `ILP_STORAGE_FOLDER` names another folder. When it is started with Docker Compose, files lie in the volume `files`, in the folder `/home/ilp/files` of the container.
`./gradlew check` runs the check of the code format, the fast tests, the integration tests, the coverage check and the check of the licences of the libraries. The integration tests start PostgreSQL and a stand-in for the file storage in containers, so Docker has to be running.
| Automatic deployment from the repository | After a push to `develop` with all checks green, the pipeline builds the image from the [`Dockerfile`](Dockerfile), publishes it and asks Render to run it, then waits until the new version answers. The application applies the migrations at start-up | Done |
