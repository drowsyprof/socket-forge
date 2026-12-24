// Starting Socket Forge from its folder: the checks, Forge's build, and the command that runs
// it. `start.mjs` runs it on its own; an app's launcher imports these to run it behind the app.
import { existsSync, readFileSync } from 'node:fs';
import { connect, createServer } from 'node:net';
import { homedir } from 'node:os';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { execSync } from './commands.mjs';
import { forksDir, hostLaunch, readBuild } from './forks.mjs';

const here = fileURLToPath(new URL('.', import.meta.url));
/** Socket Forge's folder: Forge's checkout and fork builds go in its vendor/. */
export const ROOT = resolve(here, '..');
/** Socket Forge's folder (ROOT), where Maven runs it. */
export const HOST_DIR = ROOT;
/** Forge's res/ folder in the pinned build. */
export const FORGE_RES = join(ROOT, 'vendor/forge/forge-gui/res');
/** Where fork builds go (forks.mjs). */
export const FORKS_DIR = forksDir(ROOT);
/** The script that builds a fork: `node build-fork.mjs --repo owner/name --ref branch` (docs/forge-forks.md). */
export const BUILD_FORK = join(here, 'build-fork.mjs');

/** The pinned Forge (forge-version.json). */
export const pin = () => JSON.parse(readFileSync(join(HOST_DIR, 'forge-version.json'), 'utf8'));

/** True if something is already listening on the port. */
export function listening(port) {
  return new Promise(done => {
    const socket = connect({ port, host: '127.0.0.1' });
    socket.once('connect', () => { socket.destroy(); done(true); });
    socket.once('error', () => done(false));
    socket.setTimeout(1000, () => { socket.destroy(); done(false); });
  });
}

/** A port nothing listens on, from the system. */
export function freePort() {
  return new Promise((done, failed) => {
    const s = createServer();
    s.once('error', failed);
    s.listen(0, '127.0.0.1', () => { const p = s.address().port; s.close(() => done(p)); });
  });
}

const out = (cmd, args, opts = {}) => execSync(cmd, args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], ...opts });

/**
 * Checks Node, Maven and Java, and that Forge's pinned versions agree. Returns the environment to run
 * Maven with (JAVA_HOME from FORGE_JAVA_HOME), or throws an Error that says what is missing.
 */
export function checkTools(env = process.env) {
  const [major, minor] = process.versions.node.split('.').map(Number);
  if (major < 22 || (major === 22 && minor < 12)) throw new Error(`Node 22.12 or newer is needed; this is ${process.versions.node}.`);
  const install = process.platform === 'darwin' ? ' On macOS: brew install openjdk@17 maven' : '';
  const run = { ...env };
  if (env.FORGE_JAVA_HOME) run.JAVA_HOME = env.FORGE_JAVA_HOME;
  let maven;
  try { maven = out('mvn', ['-v'], { env: run }); }
  catch { throw new Error(`Maven was not found. Socket Forge needs Maven and a Java 17 (or newer) JDK.${install}`); }
  const java = /Java version: (\d+)/.exec(maven);
  if (!java) throw new Error(`Maven found no Java. Socket Forge needs a Java 17 (or newer) JDK.${install}`);
  if (Number(java[1]) < 17) throw new Error(`Maven is using Java ${java[1]}; Socket Forge needs 17 or newer. Set FORGE_JAVA_HOME to a newer JDK.`);
  const p = pin();
  const pomVersion = /<forge\.version>([^<]+)<\/forge\.version>/.exec(readFileSync(join(HOST_DIR, 'pom.xml'), 'utf8'))?.[1];
  if (pomVersion !== p.version) throw new Error(`Forge versions disagree: forge-version.json says ${p.version}, pom.xml says ${pomVersion}. Make them match.`);
  return run;
}

/** Whether the pinned Forge is built: its jars installed and vendor/forge at the pinned commit. */
export function forgeReady() {
  const p = pin();
  const jar = join(homedir(), '.m2/repository/forge/forge-gui', p.version, `forge-gui-${p.version}.jar`);
  if (!existsSync(jar) || !existsSync(join(FORGE_RES, 'cardsfolder'))) return false;
  try { return out('git', ['rev-parse', 'HEAD'], { cwd: join(ROOT, 'vendor/forge') }).trim() === p.commit; }
  catch { return false; }
}

/** Builds the pinned Forge unless it is built (build-forge.mjs). Throws when the build fails. */
export function ensureForge({ log = console.log } = {}) {
  if (forgeReady()) return;
  log(`\n== Building Forge ${pin().version} (first run only, about a minute and a half)`);
  try { execSync(process.execPath, [join(here, 'build-forge.mjs')], { stdio: 'inherit', cwd: ROOT }); }
  catch { throw new Error('Forge did not build. The messages above say why.'); }
}

/**
 * How to run Socket Forge, on `port` or else the one in its settings: on a fork's build by its id (forks.mjs), or the pinned Forge
 * without one or when that build isn't there. Returns { command, args, cwd, env, build } for
 * spawnCommand; `build` is the fork's, or null for the pin.
 */
export function serverCommand({ port, env = process.env, build: id = null } = {}) {
  const build = id ? readBuild(FORKS_DIR, id) : null;
  const launch = build ? hostLaunch(forksDir(ROOT), build) : { mvnArgs: [], env: {} };
  return {
    command: 'mvn',
    args: ['-q', ...launch.mvnArgs, 'compile', 'exec:java', '-Dexec.mainClass=socketforge.Main'],
    cwd: HOST_DIR,
    env: { ...env, ...launch.env, ...(port ? { PORT: String(port) } : {}) },
    build,
  };
}

/**
 * Whether this is the line the server prints once it listens: on `port`, when given (Adventure's
 * output joins the server's). Its address has the admin key after `#admin=`.
 */
export const isListeningLine = (line, port) => line.startsWith(port ? `Open http://localhost:${port}/` : 'Open http://');
