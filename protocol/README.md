# protocol

Every message Socket Forge takes or sends, described once, as [JSON Schema](https://json-schema.org/). There is one file for each area.

Three things are made from these files, so they can't disagree with each other:

- Socket Forge checks each message it receives against them, and answers a wrong one with the field that is wrong.
- [`docs/protocol.md`](../docs/protocol.md), the reference for people, is generated from them with `npm run protocol`.
- The tests check that every message a client can send has a handler with the role written here.

## A message

Messages are in a file's `$defs`. The name starts with who sends it: `client.` or `server.`. Any other name in `$defs` is a type that messages share.

```json
"client.startPuzzle": {
  "description": "Starts a puzzle.",
  "x-role": "admin",
  "x-answer": "done",
  "type": "object",
  "properties": {
    "type": { "const": "startPuzzle" },
    "ref": { "$ref": "common.json#/$defs/ref" },
    "puzzle": { "type": "string", "description": "The puzzle's `id` in `puzzles`." }
  },
  "required": ["type", "puzzle"],
  "examples": [{ "type": "startPuzzle", "ref": 3, "puzzle": "PP_001" }]
}
```

| Keyword of ours | On | What it says |
| --- | --- | --- |
| `x-role` | `client.` messages | Who may send it: `player`, `leader` (of the lobby they are in), `admin` or `extension` (an extension's program). |
| `x-answer` | `client.` messages | The `type` that answers it, or `done`. An `error` can always be the answer instead. |

Every message has a `description` and at least one of `examples`.

## Which parts of JSON Schema

Socket Forge has a small checker of its own (`Schema.java`), so only these keywords can be used: `$ref`, `type`, `const`, `enum`, `properties`, `required`, `additionalProperties` (a schema, for objects used as maps), `items`, `minItems`, `maxItems`, `minimum`, `maximum`, `minLength`, `maxLength` and `oneOf`, with `title`, `description` and `examples` for people. A test fails on any other.

A field that isn't described here is allowed in a message and ignored, so newer clients and servers can talk to older ones.
