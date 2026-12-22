# Settings made by hand

Most settings of the project are stored in files of the repositories. Some are made by hand in the dashboards of GitHub and Render and cannot be read from a file. This list names them: what is set, where, why and when.

The list grows step by step: each step of the CI/CD plan adds the settings it makes. Secret values are never written here. The deploy address of a service on Render is copied after the service is switched to a ready image: the address copied before the switch was refused at the first deployment, see [the defects found by tests](defects-found-by-tests.md).

## ilp-backend

| What is set | Where | Why | When |
|---|---|---|---|
| The default branch is `develop` | GitHub: Settings, General, Default branch | The repository opens on the current state of the project. Pull requests go into `develop`, and an issue named in a pull request is closed when the pull request is merged | 07.12.2026 |
| The Blueprint `ilp` is linked to the branch `develop` | Render: Blueprints, `ilp`, Settings, Branch | Render reads `render.yaml` from `develop`, so a merged change of the file reaches the service `ilp-backend`. Before, the Blueprint was linked to the branch `feature/4-first-deploy` | 07.12.2026 |
| The organization `samitova-ekaterina` with the project `ilp-backend`, plan Free | SonarQube Cloud: sign-in with GitHub; the service is given access only to the repository `ilp-backend` | The service analyses the code of the back end in every pull request from this repository into `develop` and in `develop` itself, except when only `.md` files change | 08.12.2026 |
| The secret `SONAR_TOKEN` | GitHub: Settings, Secrets and variables, Actions | The key with which the pipeline sends the code to SonarQube Cloud. The value is created in SonarQube Cloud and kept only in GitHub Secrets | 08.12.2026 |
| The ruleset `Green pipeline for develop and main` | GitHub: Settings, Rules, Rulesets | Created from the file `.github/rulesets/green-pipeline.json` with a command, see [the pipeline](pipeline.md#the-rule-for-develop-and-main). It is listed here because GitHub keeps the ruleset outside the repository: a change of the file reaches GitHub only by that command | 08.12.2026 |
| The environment `deployed`: only the branch `develop` may deploy to it | GitHub: Settings, Environments, `deployed`, Deployment branches and tags | The job Deploy to Render declares this environment, so GitHub gives its secret only to a job of `develop` and lists every deployment of the server on [the page of the deployments](https://github.com/samitova-ekaterina/ilp-backend/deployments). Created with two commands, see [the environments](pipeline.md#the-environments) | 15.12.2026 |
| The secret `RENDER_DEPLOY_HOOK` of the environment `deployed` | GitHub: Settings, Environments, `deployed`, Environment secrets | The deploy address of the service `ilp-backend` on Render, with its key: through it the job Deploy to Render asks Render to run an image. The value is copied from Render (the service `ilp-backend`, Settings, Deploy Hook) and kept only in GitHub Secrets; when Render gives the service a new address, it is copied here again | 15.12.2026 |
| The bucket of the uploaded files, with the access level `private` | Neon Console: the project of the database, the main branch, Object storage | The application keeps uploaded files outside the database. A bucket belongs to a branch of the database, so an environment with a branch of its own gets its own bucket | 22.12.2026 |
| The key of the file storage, with the scopes `storage:read` and `storage:write` and no others | Neon Console: the project of the database, Settings, Credentials | The key stores, reads and deletes files and gives no access to the tables of the database. The secret part is shown once and is kept only in the settings of Render | Together with the values of the next row |
| The values of `ILP_STORAGE_KIND` (`s3`), `ILP_STORAGE_ENDPOINT`, `ILP_STORAGE_REGION`, `ILP_STORAGE_BUCKET`, `ILP_STORAGE_ACCESS_KEY` and `ILP_STORAGE_SECRET_KEY` | Render: the service `ilp-backend`, Environment | `render.yaml` holds only the names. Render does not ask for the value of a name added to an existing service, so the values are typed by hand. Without `ILP_STORAGE_KIND` the files lie on the disk of the service and are lost when it restarts | After the merge that brings the file storage |

## ilp-frontend

| What is set | Where | Why | When |
|---|---|---|---|
| The default branch is `develop` | GitHub: Settings, General, Default branch | The same as for ilp-backend | 07.12.2026 |
| The Blueprint `ilp-frontend` is linked to the branch `develop` | Render: Blueprints, `ilp-frontend`, Settings, Branch | Render reads `render.yaml` from `develop`, so a merged change of the file reaches the site `ilp-frontend`. Before, the Blueprint was linked to the branch `feature/5-frontend-skeleton` | 07.12.2026 |
| The ruleset `Green pipeline for develop and main` | GitHub: Settings, Rules, Rulesets | Created from the file `.github/rulesets/green-pipeline.json` with a command, see [the pipeline](pipeline.md#the-rule-for-develop-and-main). It is listed here because GitHub keeps the ruleset outside the repository: a change of the file reaches GitHub only by that command | 08.12.2026 |
