<!-- CODEGRAPH_START -->
## CodeGraph

In repositories indexed by CodeGraph (a `.codegraph/` directory exists at the repo root), reach for it BEFORE grep/find or reading files when you need to understand or locate code:

- **MCP tool** (when available): `codegraph_explore` answers most code questions in one call — the relevant symbols' verbatim source plus the call paths between them, including dynamic-dispatch hops grep can't follow. Name a file or symbol in the query to read its current line-numbered source. If it's listed but deferred, load it by name via tool search.
- **Shell** (always works): `codegraph explore "<symbol names or question>"` prints the same output.

If there is no `.codegraph/` directory, skip CodeGraph entirely — indexing is the user's decision.
<!-- CODEGRAPH_END -->

## UI design

- Use the project’s `$impeccable` skill for interface design and review, including native Android UI.
- If the project has a web UI, use the globally installed `$design-taste-frontend` when the task calls for Taste Skill. Keep the selected project stack and use the skill’s web guidance for browser-based surfaces.

## MJ Bank

- Начинай с [README](README.md), [карты проекта и команд](CONTRIBUTING.md) и [продуктового контекста](PRODUCT.md).
- Общие экраны, тема и контролы подключаются из закреплённого MJ Base. Перед изменением общего компонента прочитай [гайд MJ Base](vendor/mj-base/docs/AGENT-GUIDE.md).
- Сохраняй совместимость вкладов, напоминаний, истории Дзен-мани и обновлений поверх установленного APK. [Механизм выпуска](docs/UPDATES.md).
- Для CodeGraph и Codex используй существующую конфигурацию репозитория. На новом checkout инициализируй подмодуль командой `git submodule update --init`.
