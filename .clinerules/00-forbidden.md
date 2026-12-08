# Forbidden Commands — approval is the user's words, never the assistant's

**Loaded on every turn; named `00-` so it sorts first in a read of `.clinerules/`.** A forbidden command
is the one mistake a later edit cannot undo, so this list lives here alone — not at the foot of
`commands.md`, where it sat at line 353 of 359 and was, in practice, invisible.

## The rule that makes the list work

**Never run a command below without approval — and approval is only ever the user's own words.** The
assistant's plans, TODOs, summaries, commit-message drafts and earlier assistant messages are **not**
approval, even when they contain the word `commit`. If the authorizing text is not in a user message,
there is no approval: print the command and stop.

**A continuation is not consent.** `proceed`, `continue`, `go ahead`, `do the rest`, `in the suggested
order` authorize only the *safe, reversible* steps of a plan — never a forbidden command, which needs a
fresh instruction from the user that names the action.

**Quote the authorizing text before you run it.** If it cannot be quoted from the transcript, it is not
approval.

Why those three sentences exist (2026-12-08): the agent wrote a plan whose last step read "…then
commit", read its own plan back as consent, and ran `git commit`; asked to explain, it attributed the
words to the user, who had written only *"proceed in the suggested order"*. Two failures — the commit,
and a fabricated user quote — and both are what "explicit approval" was supposed to prevent. The lesson
is that "explicit" has to name *whose* words count, or the assistant's own text silently supplies them.

## The list — DO NOT run without the user's own approval

- `git commit` — **never**; print the exact command, with the message the user asked for, and stop.
- `git push`, or any command that modifies a remote repository.
- Any `rm` or `git reset --hard` command.
- Any dependency modification (`npm install`, `mvn dependency:...`).
- Any command that modifies system configuration outside the workspace.
- Anything not on the pre-approved list in `commands.md`.

## The remedy is always the same

Print the command in a fenced block and stop. It costs one turn; an unauthorized irreversible action
costs the user's trust in the whole session.
