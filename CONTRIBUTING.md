# Contributing

Socket Forge lets any program play Forge. Keep it general: nothing in it may name or depend on one particular app.

[The project board](https://github.com/users/drowsyprof/projects/2) has the work planned in all the repositories. Take something from **Ready**: say so on its issue, and we'll assign it to you.

## Test

```bash
npm run build-forge   # once, and after the Forge pin moves
npm test
```

`npm run scripts-test` runs only the scripts' tests and doesn't need Forge or Java.

## Rules for changes

- **Forge decides the rules.** Don't add rules here. The protocol's files check a message's shape, and `Answers.java` an answer's.
- **Send what Forge knows.** If Forge's own client shows something an app can't, send it, as a field any app can use. Send codes rather than English text to match.
- **The protocol is the contract.** Describe any new message or field in [`protocol/`](protocol/README.md) in the same pull request, and run `npm run protocol`. The tests fail for a message that isn't described or whose role differs from the code's. Raise `PROTOCOL` in `Messages.java` when a program built for the old version would stop working.
- **Give each message the lowest role that is safe.** `PLAYER` is anyone who can connect. What changes the server, its files or other people's games is for `ADMIN`.
- **Fix cards in Forge,** not here.
- **Say what you depend on.** Where the code reads one of Forge's private fields or matches its text, say so in a comment, so that moving the pin shows what broke.
- **Move the Forge pin in both places:** `forge-version.json` and `pom.xml`.

You may use LLMs. You are the author either way: understand the change and be ready to explain it.
