# For coding agents

Read [CONTRIBUTING.md](CONTRIBUTING.md) first. In addition:

- `vendor/forge/` is a build checkout. It is reset on a rebuild, so don't edit it.
- Socket Forge shares Forge's own data folder with the player's Forge. Don't delete or rewrite anything in it.
- Before you start a server, check whether port 7171 is in use. Use another port and data folder for tests (`PORT`, `SOCKET_FORGE_DATA`). Stop yours when you're done.
