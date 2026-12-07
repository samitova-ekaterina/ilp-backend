# Settings made by hand

Most settings of the project are stored in files of the repositories. Some are made by hand in the dashboards of GitHub and Render and cannot be read from a file. This list names them: what is set, where, why and when.

The list grows step by step: each step of the CI/CD plan adds the settings it makes. Secret values are never written here.

## ilp-backend

| What is set | Where | Why | When |
|---|---|---|---|
| The default branch is `develop` | GitHub: Settings, General, Default branch | The repository opens on the current state of the project. Pull requests go into `develop`, and an issue named in a pull request is closed when the pull request is merged | 07.12.2026 |
| The Blueprint `ilp` is linked to the branch `develop` | Render: Blueprints, `ilp`, Settings, Branch | Render reads `render.yaml` from `develop`, so a merged change of the file reaches the service `ilp-backend`. Before, the Blueprint was linked to the branch `feature/4-first-deploy` | 07.12.2026 |

## ilp-frontend

| What is set | Where | Why | When |
|---|---|---|---|
| The default branch is `develop` | GitHub: Settings, General, Default branch | The same as for ilp-backend | 07.12.2026 |
| The Blueprint `ilp-frontend` is linked to the branch `develop` | Render: Blueprints, `ilp-frontend`, Settings, Branch | Render reads `render.yaml` from `develop`, so a merged change of the file reaches the site `ilp-frontend`. Before, the Blueprint was linked to the branch `feature/5-frontend-skeleton` | 07.12.2026 |
