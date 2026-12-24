#!/usr/bin/env node
// Writes docs/protocol.md, the reference, from the schema files in protocol/ (protocol/README.md).
//
//   npm run protocol             writes it
//   npm run protocol -- --check  only checks the files, and that the reference is up to date
import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');

/** The areas in order: Schema.java has the list, so it is in one place. */
export const areas = readFileSync(join(root, 'src/main/java/socketforge/protocol/Schema.java'), 'utf8')
  .match(/FILES = List\.of\(([^)]*)\)/)[1].match(/\w+/g);

/** Every schema file there is, by area. */
export function load() {
  return Object.fromEntries(areas.filter(a => existsSync(join(root, 'protocol', `${a}.json`)))
    .map(a => [a, JSON.parse(readFileSync(join(root, 'protocol', `${a}.json`), 'utf8'))]));
}

/** What is missing from the files that a reader needs. Java's Schema checks the rest. */
export function problems(files) {
  const out = [];
  const messages = Object.values(files).flatMap(f => Object.keys(f.$defs));
  for (const [area, file] of Object.entries(files)) {
    if (!file.title || !file.description) out.push(`${area}.json needs a title and a description.`);
    for (const [name, def] of Object.entries(file.$defs)) {
      const [, from, type] = /^(client|server)\.(\w+)$/.exec(name) ?? [];
      const at = `${area}.json ${name}`;
      if (!def.description) out.push(`${at} needs a description.`);
      if (!from) continue;
      if (def.properties?.type?.const !== type) out.push(`${at}: its type must be the const "${type}".`);
      if (!def.required?.includes('type')) out.push(`${at}: type must be required.`);
      if (!def.examples?.length) out.push(`${at} needs an example.`);
      if (from === 'client') {
        if (!['player', 'leader', 'admin', 'extension'].includes(def['x-role'])) out.push(`${at} needs x-role: player, leader, admin or extension.`);
        if (!messages.includes(`server.${def['x-answer']}`)) out.push(`${at}: its x-answer, ${def['x-answer']}, isn't a server message.`);
        if (!def.properties.ref) out.push(`${at} needs ref.`);
      } else if (def['x-role'] || def['x-answer']) out.push(`${at}: only client messages have x-role and x-answer.`);
      for (const [field, s] of Object.entries(def.properties ?? {}))
        if (!['type', 'ref'].includes(field) && !s.description && !s.$ref) out.push(`${at}: ${field} needs a description.`);
    }
  }
  return out;
}

const anchor = s => s.toLowerCase().replace(/[^\w -]/g, '').replaceAll(' ', '-');

/** A schema as a short type: `text`, `list of [card](#card)`. */
function shape(s) {
  if (s.$ref) { const name = s.$ref.split('/').pop(); return `[${name}](#${anchor(name)})`; }
  if ('const' in s) return `\`${JSON.stringify(s.const)}\``;
  if (s.enum) return s.enum.map(v => `\`${JSON.stringify(v)}\``).join(', ');
  if (s.oneOf) return s.oneOf.map(shape).join(' or ');
  const words = { string: 'text', integer: 'whole number', number: 'number', boolean: 'true or false', null: 'null' };
  return [s.type ?? 'any'].flat().map(t => t === 'array' ? `list of ${s.items ? shape(s.items) : 'anything'}`
    : t === 'object' ? (s.additionalProperties ? `object of ${shape(s.additionalProperties)}` : 'object') : words[t] ?? 'any value').join(' or ');
}

function rows(def, prefix = '') {
  return Object.entries(def.properties ?? {}).flatMap(([name, s]) => {
    if (!prefix && ['type', 'ref'].includes(name)) return [];
    const inner = s.properties ? s : s.items?.properties ? s.items : null;
    const text = [s.description, def.required?.includes(name) ? '' : '*Optional.*'].filter(Boolean).join(' ');
    return [`| \`${prefix}${name}\` | ${shape(s)} | ${text.replaceAll('\n', ' ').replaceAll('|', '\\|')} |`,
      ...(inner ? rows(inner, `${prefix}${name}${s.items ? '[]' : ''}.`) : [])];
  });
}

/** The reference, as Markdown. */
export function reference(files) {
  const out = ['# Protocol reference', '<!-- Written by scripts/protocol.mjs from protocol/. Change the files there. -->',
    `Protocol version ${readFileSync(join(root, 'src/main/java/socketforge/protocol/Messages.java'), 'utf8').match(/PROTOCOL = (\d+)/)[1]}. JSON over a WebSocket at \`/ws\`. → is a message to the server and ← one from it.`,
    Object.values(files).map(f => `- [${f.title}](#${anchor(f.title)})`).join('\n')];
  for (const f of Object.values(files)) {
    out.push(`## ${f.title}`, f.description);
    for (const [name, def] of Object.entries(f.$defs)) {
      const [, from, type] = /^(client|server)\.(\w+)$/.exec(name) ?? [];
      out.push(from ? `### ${from === 'client' ? '→' : '←'} ${type}` : `### ${name}`);
      if (from === 'client') out.push(`${{ admin: 'Admin only. ', leader: 'For the lobby\'s leader. ', extension: 'For extension programs. ' }[def['x-role']] ?? ''}Answered with \`${def['x-answer']}\`.`);
      out.push(def.description);
      const table = rows(def);
      if (table.length) out.push(['| Field | Is | |', '| --- | --- | --- |', ...table].join('\n'));
      else if (!from) out.push(`Is ${shape(def)}.`);
      for (const e of def.examples ?? []) out.push('```json\n' + JSON.stringify(e, null, 1).replace(/\n\s*/g, ' ') + '\n```');
    }
  }
  return out.join('\n\n') + '\n';
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const files = load(), wrong = problems(files), path = join(root, 'docs/protocol.md');
  for (const a of areas) if (!files[a]) console.log(`Not written yet: protocol/${a}.json`);
  if (wrong.length) { console.error(wrong.join('\n')); process.exit(1); }
  const text = reference(files);
  if (process.argv.includes('--check')) {
    if (!existsSync(path) || readFileSync(path, 'utf8').replaceAll('\r\n', '\n') !== text) { console.error('docs/protocol.md is out of date. Run npm run protocol.'); process.exit(1); }
  } else writeFileSync(path, text);
}
