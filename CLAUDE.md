@AGENTS.md

## Saving tokens
- Read only the files the task needs. Search before opening large files, and read line ranges of OwnTVShell.kt, never the whole file.
- Run Gradle with --quiet and show only failures and the final result.
- Do not start subagents unless I ask.
- Wait for CI with one command (gh run watch --exit-status), without printing its full log.
- Keep reports short: results, problems, decisions needed.

## Environment
- If JAVA_HOME or ANDROID_HOME is missing, run: eval "$(mise env)".

## Testing on devices
- My TV is for me, not for testing. Never navigate on it, take screenshots on it, or open apps on it.
- Test on an Android TV emulator (1080p, headless). If none exists, tell me what must be downloaded and its size, and wait for my OK.
- Finish all parts first, then do one test round with at most 6 screenshots. Fix clear problems, then at most 3 more. Anything still open goes in the report.
