## How to start the application on a computer

The file [`docker-compose.yml`](docker-compose.yml) starts the database and the server with one command. Only Docker with Docker Compose is needed, for example Docker Desktop; neither Java nor PostgreSQL has to be installed for the ready image. The commands are run in the root of the repository. Each `docker compose` command names the file, the set and the settings itself, so variables of another Compose project in the same window, such as `COMPOSE_FILE` or `COMPOSE_PROJECT_NAME`, change nothing.

1. Only before the first start, copy the sample of the settings and write passwords of your own, of letters and digits, into the new file `.env`. Git ignores this file. The commands leave a file `.env` that is there already as it is: without its passwords the server cannot enter the old database. After an update of the repository compare it with `.env.example` and add the lines that it does not have.

   In Git Bash, Linux and macOS:

   ```
   test -e .env || cp .env.example .env
   ```

   In PowerShell:

   ```
   if (-not (Test-Path .env)) { Copy-Item .env.example .env }
   ```

2. Take the images: PostgreSQL and the server of the newest version of `develop` that runs on Render:

   ```
   docker compose --file docker-compose.yml --project-name ilp --env-file .env pull
   ```

3. Start the set:

   ```
   docker compose --file docker-compose.yml --project-name ilp --env-file .env up -d
   ```

In about half a minute [`http://localhost:8080/actuator/health`](http://localhost:8080/actuator/health) answers `UP`, and [`http://localhost:8080/swagger-ui.html`](http://localhost:8080/swagger-ui.html) shows the description of the API. At the first start PostgreSQL creates the accounts and the database from [`local/database-accounts.sql`](local/database-accounts.sql), and the server applies the migrations.

| To do | Command |
|---|---|
| Start the set again, with the data and the settings as they were | `docker compose --file docker-compose.yml --project-name ilp --env-file .env up -d` |
| Read the log of the server | `docker compose --file docker-compose.yml --project-name ilp --env-file .env logs server` |
| Stop the set and keep the data | `docker compose --file docker-compose.yml --project-name ilp --env-file .env down` |
| See the volumes of the set | `docker volume ls --filter label=com.docker.compose.project=ilp` |
| Stop the set and erase the database and the uploaded files: the volumes `ilp_database` and `ilp_files`, nothing else | `docker compose --file docker-compose.yml --project-name ilp --env-file .env down --volumes` |
| Run the server built from the code of this folder; the build needs a JDK 25 | `./gradlew bootJar`, then `docker build --tag ilp-backend:mine .`, then `ILP_SERVER_IMAGE=ilp-backend:mine` in `.env` and `docker compose --file docker-compose.yml --project-name ilp --env-file .env up -d` |

- **Examples.** The set starts without users. With `ILP_LIQUIBASE_CONTEXTS=test` in `.env` the first start also adds the invented users, materials and lessons of the test data. This is chosen before the first start: the examples cannot be added to a database that was created without them, the server then stops with an error, and they are removed only together with all the data.
- **Data.** The database lies in the volume `ilp_database` and the uploaded files in the volume `ilp_files`; both stay when the containers are removed or replaced.
- **Passwords.** They are set at the first start. After a change of `LIQUIBASE_COMMAND_PASSWORD` or `ILP_APP_PASSWORD` in `.env` the server cannot enter the old database and stops, and a new `ILP_DB_ADMIN_PASSWORD` has no effect on it, so the data is erased first.
- **An interrupted first start.** When the first start was broken off before the accounts were created, Compose says that the database is unhealthy. Erase the data and start again.
- **Settings of the computer.** A variable with the same name that is set in the system, for example `ILP_APP_PASSWORD`, is used instead of the line in `.env`.
- **Port.** The server answers only on this computer. When the port 8080 is taken, `ILP_SERVER_PORT` in `.env` names another one; before the next start run `docker compose --file docker-compose.yml --project-name ilp --env-file .env down`, otherwise Docker may start the server without its network. The database has no port outside the set; `docker compose --file docker-compose.yml --project-name ilp --env-file .env exec database psql -U postgres -d ilp` opens it.
- **Letters** are not sent: the set has no key of the mail service. Instead of a letter the server writes a warning to its log.
- **The front end** is not in this set; it is started by its own command, see [its repository](https://github.com/samitova-ekaterina/ilp-frontend).

In every run that checks the code the pipeline starts this set and asks it one request, see [the pipeline](docs/pipeline.md).

- [`Dockerfile`](Dockerfile) builds the image from the application file in `build/libs`, so on a computer `./gradlew bootJar` comes first: the first stage splits the file into the layers of Spring Boot, the second holds only Java 25 and those layers and runs as an ordinary user.
With the kind `s3` the application does not start while one of the other five values is empty, and the error names every empty one. On the computer of a developer none of the six is needed. When the application is started with Java, files lie in the folder `ilp-files` among the temporary files, and `ILP_STORAGE_FOLDER` names another folder. When it is started with Docker Compose, files lie in the volume `files`, in the folder `/home/ilp/files` of the container.
`./gradlew check` runs the check of the code format, the fast tests, the integration tests, the coverage check and the check of the licences of the libraries. The integration tests start PostgreSQL and a stand-in for the file storage in containers, so Docker has to be running.
| Automatic deployment from the repository | After a push to `develop` with all checks green, the pipeline builds the image from the [`Dockerfile`](Dockerfile), publishes it and asks Render to run it, then waits until the new version answers. The application applies the migrations at start-up | Done |
