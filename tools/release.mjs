// Run from any directory with Node 22+, npm, JDK 17 and Maven 3.9.
import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { execFileSync, spawn } from 'node:child_process'
import { copyFileSync, cpSync, existsSync, mkdirSync, mkdtempSync, readFileSync,
  readdirSync, renameSync, rmSync, writeFileSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = fileURLToPath(new URL('../', import.meta.url))
process.chdir(root)
const args = process.argv.slice(2)
assert(args.length === 0 || (args.length === 1 && args[0] === '--check'),
  'Usage: node tools/release.mjs [--check]')
const web = 'frontend-src'
const resources = 'src/main/resources'
const staticDir = resources + '/static'
const meta = 'xuejitai-build.json'
const win = process.platform === 'win32'
const bundled = resolve('target/tools/apache-maven-3.9.11/bin')
const env = { ...process.env }
if (win && existsSync(join(bundled, 'mvn.cmd'))) {
  const key = Object.keys(env).find(k => k.toLowerCase() === 'path')
  env[key] = bundled + ';' + env[key]
}

function run(cmd, params, cwd) {
  // Windows npm/mvn are .cmd files. Only fixed commands and arguments use cmd.exe.
  const batch = win && ['npm', 'mvn'].includes(cmd)
  execFileSync(batch ? 'cmd.exe' : cmd,
    batch ? ['/d', '/c', cmd + '.cmd', ...params] : params,
    { cwd, env, stdio: 'inherit', windowsHide: true })
}

const read = path => readFileSync(path, 'utf8')
const json = path => JSON.parse(read(path))
const sha = bytes => createHash('sha256').update(bytes).digest('hex')
const hashFile = path => sha(readFileSync(path))
function files(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
    const path = dir + '/' + entry.name
    if (entry.isDirectory()) return files(path)
    assert(entry.isFile(), 'Unexpected file type: ' + path)
    return [path]
  }).sort()
}

// Track actual production sources, including uncommitted edits. Ignore old Vue outputs.
function sources() {
  const inputs = ['pom.xml', 'tools/release.mjs', ...files('src/main').filter(keep),
    ...files(web + '/src'), ...files(web + '/public'),
    ...['index.html','package.json','package-lock.json','vite.config.js'].map(p => web + '/' + p)]
  return sha(JSON.stringify(inputs.map(path => {
    const bytes = readFileSync(path)
    return [path, sha(bytes.includes(0) ? bytes : bytes.toString().replaceAll('\r\n', '\n'))]
  })))
}
function keep(path) {
  return !path.startsWith(staticDir + '/') || path === staticDir + '/console.html'
}
function fingerprint(dir) {
  return Object.fromEntries(files(dir).map(p => [p.slice(dir.length + 1), hashFile(p)]))
}

const version = json(web + '/package.json').version
const lock = json(web + '/package-lock.json')
const pom = read('pom.xml').replace(/<parent>[\s\S]*?<\/parent>/, '')
assert.match(version, /^[\w.-]+$/)
for (const value of [lock.version, lock.packages[''].version, pom.match(/<version>([^<]+)</)?.[1]]) {
  assert.equal(value, version, 'Version mismatch: pom.xml, package.json and package-lock.json')
}
const source = sources()
mkdirSync('target', { recursive: true })
const work = mkdtempSync(resolve('target/release-'))
const unpacked = work + '/unpacked'
function verify(jar) {
  mkdirSync(unpacked)
  run('jar', ['xf', resolve(jar), 'META-INF/MANIFEST.MF', 'BOOT-INF/classes'], unpacked)
  const classes = unpacked + '/BOOT-INF/classes'
  assert(existsSync(classes + '/' + meta), 'Missing release metadata. Run node tools/release.mjs')
  const info = json(classes + '/' + meta)
  assert.equal(info.version, version, 'Outdated app.jar version')
  assert.equal(info.source, sources(), 'Stale app.jar: run node tools/release.mjs')
  const manifest = read(unpacked + '/META-INF/MANIFEST.MF')
  assert(manifest.split(/\r?\n/).includes('Implementation-Version: ' + version))
  assert(manifest.includes('Start-Class: '))
  assert.deepEqual(fingerprint(classes + '/static'), info.assets, 'Packaged web files differ')
  for (const name of ['console.html', 'index.html']) assert(info.assets[name], name)
  const html = read(classes + '/static/index.html')
  const refs = [...html.matchAll(/(?:src|href)="(?:\.\/|\/)?(assets\/[^"]+)"/g)].map(m => m[1])
  assert(refs.some(p => p.endsWith('.js')) && refs.some(p => p.endsWith('.css')))
  for (const ref of refs) assert(info.assets[ref], 'Missing asset: ' + ref)
  console.log('Verified', version, 'source', info.source, 'assets', Object.keys(info.assets).length)
}

// Exercise the same JRE as the Windows launcher. No file database or fixed port.
async function smoke(jar, assets) {
  const java = win && existsSync('jre/bin/java.exe') ? resolve('jre/bin/java.exe') : 'java'
  const child = spawn(java, ['-jar', jar, '--server.address=127.0.0.1', '--server.port=0',
    '--spring.profiles.active=h2',
    '--spring.datasource.url=jdbc:h2:mem:release;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1'],
    {cwd:work, windowsHide:true, stdio:['ignore','pipe','pipe']})
  let log = ''
  child.stdout.on('data', chunk => { log += chunk })
  child.stderr.on('data', chunk => { log += chunk })
  child.on('error', err => { log += err.message })
  const closed = new Promise(done => child.once('close', done))
  try {
    for (let i=0; i<120 && child.pid && child.exitCode === null; i++) {
      const port = log.match(/Tomcat started on port\(s\): (\d+)/)?.[1]
      if (!port) { await delay(500); continue }
      const get = async path => {
        const response = await fetch('http://127.0.0.1:' + port + path, {signal:AbortSignal.timeout(10000)})
        assert.equal(response.status, 200, path)
        return response
      }
      assert.equal((await (await get('/api/health')).json()).data.status, 'UP')
      for (const [name, hash] of Object.entries(assets)) {
        const response = await get(name === 'index.html' ? '/' : '/' + name)
        assert.equal(sha(Buffer.from(await response.arrayBuffer())), hash, name)
      }
      console.log('Isolated H2 health and all HTTP assets OK:', java)
      return
    }
    throw new Error('JAR startup failed: ' + log.slice(-1500))
  } finally {
    child.kill()
    await closed
  }
}

async function build() {
  run(process.execPath, ['--test', 'review.test.js'], web)
  run('npm', ['run', 'build', '--', '--outDir', '../target/' + work.split(/[\\/]/).pop() + '/vue'], web)
  // A private Maven project prevents stale classes, hashed chunks and old JaCoCo data.
  copyFileSync('pom.xml', work + '/pom.xml')
  for (const path of files('src').filter(keep)) {
    const dest = work + '/' + path
    mkdirSync(dest.slice(0, dest.lastIndexOf('/')), {recursive:true})
    copyFileSync(path, dest)
  }
  const dest = work + '/' + staticDir
  assert(!existsSync(work + '/vue/console.html'), 'Vue must not replace console.html')
  cpSync(work + '/vue', dest, {recursive:true})
  const assets = fingerprint(dest)
  writeFileSync(work + '/' + resources + '/' + meta, JSON.stringify({version,source,assets}))
  run('mvn', ['-B','-ntp','verify','-Dmaven.compiler.release=8','-DverifyApiCoverage=true'], work)
  const output = work + '/target'
  const jar = output + '/xuejitai-backend-' + version + '.jar'
  verify(jar)
  assert.deepEqual(fingerprint(unpacked + '/BOOT-INF/classes/static'), assets)
  await smoke(jar, assets)
  assert.equal(sources(), source, 'Source changed during build')
  const digest = hashFile(jar)
  const staged = work + '/app.jar'
  copyFileSync(jar, staged)
  assert.equal(hashFile(staged), digest)
  if (existsSync('app.jar')) copyFileSync('app.jar', output + '/previous.jar')
  if (existsSync('target/release')) {
    assert(existsSync('target/release/classes/' + meta), 'Unexpected target/release directory')
    renameSync('target/release', work + '/previous-release')
  }
  renameSync(output, 'target/release')
  // Rename on the same volume, never truncate a running or last-known-good package.
  renameSync(staged, 'app.jar')
  assert.equal(hashFile('app.jar'), digest)
  console.log('Reports and original JAR: target/release/')
}

try {
  if (args.length) verify('app.jar')
  else await build()
  console.log('app.jar SHA-256', hashFile('app.jar'))
} finally {
  if (existsSync(work + '/previous-release') && !existsSync('target/release')) {
    renameSync(work + '/previous-release', 'target/release')
  }
  rmSync(work, {recursive:true, force:true, maxRetries:3})
}
