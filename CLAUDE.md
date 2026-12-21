@AGENTS.md

## Saving tokens
- Read only the files the task needs. Search before opening large files, and read line ranges of OwnTVShell.kt, never the whole file.
- Never hide build output; if any Gradle task fails, stop and report before installing or pushing.
- Do not start subagents unless I ask.
- Wait for CI with one command (gh run watch --exit-status), without printing its full log.
- Keep reports short: results, problems, decisions needed.

## Environment
- If JAVA_HOME or ANDROID_HOME is missing, run: eval "$(mise env)".
