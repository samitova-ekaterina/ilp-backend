-- The accounts and the database of the local environment. PostgreSQL runs this file as its administrator, once, when the data is still empty.
-- The passwords come from the environment of the container; docker-compose.yml passes them from the file .env.
\getenv owner_password LIQUIBASE_COMMAND_PASSWORD
\getenv app_password ILP_APP_PASSWORD

-- Applies the migrations; one of them creates the other roles.
CREATE ROLE ilp_owner LOGIN CREATEROLE PASSWORD :'owner_password';
CREATE DATABASE ilp OWNER ilp_owner ENCODING 'UTF8' TEMPLATE template0;

-- The application works under ilp_app. Its rights come from ilp_write, which the migrations then find ready. All or nothing: a first start
-- that is broken off leaves no account without its rights, and Compose then does not call the database ready.
BEGIN;
CREATE ROLE ilp_write NOLOGIN;
CREATE ROLE ilp_app LOGIN PASSWORD :'app_password';
GRANT ilp_write TO ilp_app;
COMMIT;
