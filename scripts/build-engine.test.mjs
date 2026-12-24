import assert from 'node:assert/strict';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { Readable } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import { test } from 'node:test';
import { counted, packCards, reason } from './build-engine.mjs';

test('a download says how much has come, and passes on every byte', async () => {
  const said = [];
  let time = 0, bytes = 0;
  const chunks = Array.from({ length: 4 }, () => Buffer.alloc(1e6));
  await pipeline(Readable.from(chunks), counted(line => said.push(line), () => (time += 400)), async source => { for await (const c of source) bytes += c.length; });
  assert.equal(bytes, 4e6);
  assert.deepEqual(said, ['Downloaded 3 MB']);
});

test('a failed request says why', () => {
  assert.equal(reason(Object.assign(new TypeError('fetch failed'), { cause: { code: 'ENOTFOUND' } })), 'fetch failed (ENOTFOUND)');
  assert.equal(reason(new Error('HTTP 404')), 'HTTP 404');
});

/** A small cardsfolder. */
function cards(t) {
  const dir = mkdtempSync(join(tmpdir(), 'socket-forge-cards-'));
  t.after(() => rmSync(dir, { recursive: true, force: true }));
  const folder = join(dir, 'cardsfolder');
  mkdirSync(join(folder, 's'), { recursive: true });
  writeFileSync(join(folder, 's', 'storm_crow.txt'), 'Name:Storm Crow\n');
  return folder;
}

test("Forge's cards are packed into the zip that Forge looks for", t => {
  const folder = cards(t);
  packCards(folder);
  assert.deepEqual(readdirSync(folder), ['cardsfolder.zip']);
  assert.ok(readFileSync(join(folder, 'cardsfolder.zip'), 'latin1').includes('s/storm_crow.txt'));
  assert.ok(!existsSync(`${folder}.zip`));
});

test('cards that can\'t be packed stay in their files', t => {
  const folder = cards(t), said = [];
  packCards(folder, { jar: join(folder, 'no-such-jar'), say: line => said.push(line) });
  assert.deepEqual(readdirSync(folder), ['s']);
  assert.equal(said.length, 1);
});
