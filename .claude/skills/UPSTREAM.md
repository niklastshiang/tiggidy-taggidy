# Where these skills come from

The 26 skill folders here are an unchanged copy of `skills/` from
[addyosmani/agent-skills](https://github.com/addyosmani/agent-skills), version 0.6.21, commit
`702dac3bb2282d8c88c003acb15070e21331cd08` (2026-12-22), copied on 2026-12-28. Licence: MIT,
`LICENSE` in this folder.

- **Why a copy and not the plugin:** Claude's cloud sessions do not add a marketplace that a
  repository declares in `.claude/settings.json`, but they load `.claude/skills/`
  ([documentation](https://code.claude.com/docs/en/cloud-environments), 2026-12-28).
- **Which rules win:** `CLAUDE.md`, *Skills*. What this project does differently stands there, so
  these files stay unchanged and can be replaced as a whole.
- **Not copied:** the plugin's slash commands (`/spec`, `/build`, `/ship` …), its reviewer agents
  and its hooks. A skill that points to `agents/` works without them.
- **Without use here:** `browser-testing-with-devtools` needs a web page and the Chrome DevTools MCP
  server; the scripts of `accessibility-engineering` check web pages, not Compose.
- **Next to the plugin:** where the `agent-skills` plugin is installed as well, each skill is listed
  twice, as `<name>` and as `agent-skills:<name>`.

To update: read the upstream changes between the commit above and the new one, scripts included,
replace the 26 folders and `LICENSE`, and write the new version, commit and date here.
