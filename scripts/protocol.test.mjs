import assert from 'node:assert/strict';
import { globSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import test from 'node:test';
import { load, problems, reference } from './protocol.mjs';

test('every message is described as protocol/README.md asks', () => assert.deepEqual(problems(load()), []));

test('docs/protocol.md is up to date (npm run protocol)', () => {
  const written = readFileSync(new URL('../docs/protocol.md', import.meta.url), 'utf8').replaceAll('\r\n', '\n');
  assert.ok(written === reference(load()));
});

test('the error table lists the codes the server uses, and no others', () => {
  const src = fileURLToPath(new URL('../src', import.meta.url));
  const java = globSync('{main,adventure}/java/socketforge/**/*.java', { cwd: src }).map(f => readFileSync(`${src}/${f}`, 'utf8')).join('\n');
  const listed = new Set([...load().common.$defs['server.error'].description.matchAll(/^\| (`.*?) \|/gm)].flatMap(row => [...row[1].matchAll(/`(\w+)`/g)].map(m => m[1])));
  listed.delete('code');
  assert.deepEqual([...listed].filter(code => !java.includes(`"${code}"`)), [], 'listed, but not used');
  const used = new Set([...java.matchAll(/\b(?:error|refuse)\(.*, "([a-z]\w+)"\)|\bRefused\("(\w+)"/g)].map(m => m[1] ?? m[2]));
  assert.deepEqual([...used].filter(code => !listed.has(code)), [], 'used, but not listed');
});
