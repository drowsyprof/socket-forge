// Runs Socket Forge: builds Forge if it isn't built, then starts the server. It prints the address
// that opens it as its admin.
//
//   node scripts/start.mjs [--build <id>]     (or: npm start)
//
// --build runs it on a fork's build (build-fork.mjs, docs/forge-forks.md) in place of the pinned Forge. Its settings
// are in docs/settings.md.
import { spawnCommand, stopTree } from './commands.mjs';
import { FORKS_DIR, serverCommand, checkTools, ensureForge } from './launch.mjs';

const at = process.argv.indexOf('--build');
const build = at > 0 ? process.argv[at + 1] : null;

function fail(message) {
  console.error(`\n${message}\n`);
  process.exit(1);
}

let env;
try { env = checkTools(); } catch (e) { fail(e.message); }
try { ensureForge(); } catch (e) { fail(e.message); }

let child = null;
let stopping = false;
const stop = () => { stopping = true; if (child) stopTree(child); };
process.on('SIGINT', stop);
process.on('SIGTERM', stop);

function run() {
  const c = serverCommand({ env, build });
  if (build && !c.build) fail(`There is no finished build ${build} in ${FORKS_DIR}.`);
  console.log(`\n== Starting Socket Forge${c.build ? ` (Forge ${c.build.repo} ${c.build.ref})` : ''}. Stop with Ctrl-C.`);
  child = spawnCommand(c.command, c.args, { cwd: c.cwd, env: c.env, stdio: ['ignore', 'inherit', 'inherit'] });
  child.once('exit', code => {
    console.log(`\nSocket Forge stopped${code ? ` (exit code ${code})` : ''}.`);
    process.exitCode = code ?? 0;
  });
}
run();
