// Windows, Node 20+, MySQL 8.0 / 8.4. Only starts a private server in a new directory.
import { createRequire } from 'node:module'
import assert from 'node:assert/strict'
import { spawn, spawnSync } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { mkdirSync, mkdtempSync, readFileSync, writeFileSync, unlinkSync, openSync, closeSync, rmSync, existsSync } from 'node:fs'
import { resolve, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { setTimeout as delay } from 'node:timers/promises'
import { createServer } from 'node:net'

process.chdir(fileURLToPath(new URL('../', import.meta.url)))
const bin = process.env.MYSQL_BIN || 'C:/Program Files/MySQL/MySQL Server 8.4/bin'
const mysqld = join(bin, 'mysqld.exe')
const mysql = join(bin, 'mysql.exe')
const secret = () => randomBytes(32).toString('hex')
const admin = secret(), password = secret(), signing = secret()
mkdirSync('target', {recursive:true})
const dir = mkdtempSync(resolve('target/mysql-check-'))
const data = join(dir, 'db')
const init = join(dir, 'init.sql')
const host = '127.0.0.1'
async function port() {
  const listener = createServer()
  await new Promise((ok, fail) => listener.once('error',fail).listen(0,host,ok))
  const n = listener.address().port
  await new Promise(ok => listener.close(ok))
  return n
}
const dbPort = await port()
let httpPort = await port()
while (httpPort === dbPort) httpPort = await port()
const base = 'http://' + host + ':' + httpPort + '/api'
const flags = ['--no-defaults','--datadir=' + data]
const options = {windowsHide:true, encoding:'utf8', timeout:60000}
let db, app
function run(exe, args, extra={}) {
  const r = spawnSync(exe, args, {...options,...extra})
  if (r.error) throw r.error
  if (r.status !== 0) throw Error(r.stderr.replaceAll(password,'***').replaceAll(admin,'***'))
  return r.stdout.trim()
}
function sql(input) {
  // MySQL 8.0 lacks --no-login-paths. Isolate the login file in the fresh directory.
  return run(mysql, ['--no-defaults','--protocol=TCP','-h',host,'-P',String(dbPort),
    '-uroot','--ssl-mode=REQUIRED','--default-character-set=utf8mb4','-BN','--connect-timeout=2'],
    {input,env:{...process.env,MYSQL_TEST_LOGIN_FILE:join(dir,'unused.mylogin.cnf'),MYSQL_PWD:admin}})
}
function start(exe,args,name,env={}) {
  const fd = openSync(join(dir,name+'.log'),'a')
  const child = spawn(exe,args,{windowsHide:true,env:{...process.env,...env},stdio:['ignore',fd,fd]})
  closeSync(fd)
  child.on('error',err => {child.failure = err})
  return child
}
async function wait(child, check) {
  let last
  for(let i=0;i<90;i++) {
    if(child.failure || child.exitCode !== null) throw child.failure || Error('启动失败，查看 ' + dir)
    try { if(await check()) return } catch(e) { last=e }
    await delay(500)
  }
  throw last || Error('等待服务超时')
}
async function boot(first) {
  db = start(mysqld, [...flags,'--console','--bind-address='+host,'--port='+dbPort,'--mysqlx=OFF',
    '--innodb-buffer-pool-size=64M','--skip-log-bin',...(first ? ['--init-file='+init] : [])], 'mysql')
  await wait(db,()=>sql('SELECT 1')==='1')
  assert.equal(resolve(sql('SELECT @@datadir').replaceAll('\\\\','\\')),resolve(data))
  console.log('MySQL',sql('SELECT VERSION(),@@port,@@default_storage_engine'), 'verified local datadir')
  if(first) {
    unlinkSync(init)
    // Reconstruct the previous schema only in this disposable server.
    const schema = readFileSync('db/mysql/01-schema.sql','utf8')
    sql(schema.split('CREATE TABLE IF NOT EXISTS t_seen')[0].replace(/^ +(?:remark|owner_no|failed_attempts|locked_until|credits) +.*$/gm, ''))
    sql('USE xuejitai;\n'+readFileSync('db/mysql/02-seed.sql','utf8'))
    const column = "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='xuejitai' AND table_name='t_grade' AND column_name='remark'"
    assert.equal(sql(column),'0')
    const original = snapshot()
    const upgrade = 'USE xuejitai;\n' + readFileSync('db/mysql/03-grade-remark.sql','utf8')
      + '\n' + readFileSync('db/mysql/04-upgrade-1.2.sql','utf8')
    sql(upgrade)
    assert.equal(sql(column),'1')
    sql("UPDATE xuejitai.t_grade SET remark='旧库复核' WHERE id=6001")
    sql(upgrade)
    assert.equal(snapshot(),original)
    assert.equal(sql("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='xuejitai' AND ((table_name='t_user' AND column_name IN ('failed_attempts','locked_until')) OR (table_name IN ('t_student','t_class') AND column_name='owner_no') OR (table_name='t_course' AND column_name='credits'))"),'5')
    assert.equal(sql("SELECT remark FROM xuejitai.t_grade WHERE id=6001"),'旧库复核')
    console.log('PASS: old schema, repeated migration and preserved score + remark')
    const workflowCount = () => sql("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='xuejitai' AND table_name IN ('t_seen','t_request','t_offering','t_exam','t_elective','t_support')")
    assert.equal(workflowCount(),'0')
    const grades = schemaName => sql('SELECT * FROM '+schemaName+'.t_grade ORDER BY id')
    const before = grades('xuejitai')
    const dump = run(join(bin,'mysqldump.exe'), ['--no-defaults','--protocol=TCP','-h',host,'-P',String(dbPort),
      '-uroot','--ssl-mode=REQUIRED','--single-transaction','--set-gtid-purged=OFF','xuejitai'],
      {env:{...process.env,MYSQL_TEST_LOGIN_FILE:join(dir,'unused.mylogin.cnf'),MYSQL_PWD:admin}})
    sql('CREATE DATABASE restored CHARACTER SET utf8mb4; USE restored;\n'+dump)
    assert.equal(grades('restored'),before)
    const workflows = 'USE xuejitai;\n'+readFileSync('db/mysql/05-academic-workflows.sql','utf8')
    sql(workflows)
    assert.equal(workflowCount(),'6')
    sql(workflows)
    assert.equal(grades('xuejitai'),before)
    console.log('PASS: backup restore, 05 migration twice, six tables, all grade rows preserved')
    sql("CREATE USER 'xjt'@'127.0.0.1' IDENTIFIED BY '"+password+"' REQUIRE SSL; GRANT SELECT,INSERT,UPDATE,DELETE ON xuejitai.* TO 'xjt'@'127.0.0.1';")
  }
  app = start(resolve('jre/bin/java.exe'), ['-jar','app.jar','--spring.profiles.active=mysql,prod',
    '--server.address='+host,'--server.port='+httpPort], 'app', {
    XJT_DB_URL:'jdbc:mysql://'+host+':'+dbPort+'/xuejitai?sslMode=REQUIRED&serverTimezone=Asia/Shanghai&characterEncoding=UTF-8',
    XJT_DB_USERNAME:'xjt',XJT_DB_PASSWORD:password,XJT_AUTH_SECRET:signing
  })
  await wait(app,async()=> (await fetch(base+'/health',{signal:AbortSignal.timeout(4000)})).ok)
  assert.ok(Number(sql("SELECT COUNT(*) FROM information_schema.processlist WHERE user='xjt' AND db='xuejitai'"))>0)
  console.log('mysql,prod health UP, connected as xjt')
}
async function stop() {
  for(const child of [app,db]) {
    if(!child?.pid || child.exitCode!==null || child.signalCode) continue
    if(child===db) {
      try { sql('SHUTDOWN') } catch { child.kill() }
    } else child.kill()
    for(let i=0;i<100 && child.exitCode===null && !child.signalCode;i++) await delay(150)
    assert.ok(child.exitCode!==null || child.signalCode,'服务未退出')
  }
}
async function api(path,token,body,method='POST',expected=200) {
  const csv=typeof body==='string'
  const res=await fetch(base+path,{method:body===undefined?'GET':method,signal:AbortSignal.timeout(15000),
    headers:{'Content-Type':csv?'text/csv':'application/json',...(token?{Authorization:'Bearer '+token}:{})},
    body:csv?body:JSON.stringify(body)})
  const json=await res.json()
  if(expected) assert.equal(res.status,expected,path+' '+json.code+' '+json.message)
  return expected===200?json.data:{status:res.status,code:json.code}
}
const login=async username=>(await api('/auth/login',null,{username,password:'123456'})).token
const batch='/courses/CS101/batches/id-3001'
const studentGrade=async token=>(await api('/student/grades?semester=2026-1',token)).grades.find(g=>g.code==='CS101').score
const snapshot=()=>sql('SELECT b.version,g.score,b.status FROM xuejitai.t_batch b JOIN xuejitai.t_grade g ON b.id=g.batch_id WHERE b.id=3001 AND g.student_no=20230101')
try {
  run(mysqld,[...flags,'--initialize-insecure','--console'])
  writeFileSync(init,"ALTER USER 'root'@'localhost' IDENTIFIED BY '"+admin+"';\n")
  await boot(true)
  const teacher=await login('T0012'), learner=await login('20230201')
  const event=(await api('/desk',learner)).items.find(x=>x.id.startsWith('batch-3005-'))
  assert.ok(event && !event.read)
  await api('/desk/read',learner,[event.id])
  const support='/insights/6079'
  await api(support,teacher,{action:'plan',note:'复习'})
  await api(support,learner,{action:'reply',note:'已完成'})
  await api(support,teacher,{action:'close',note:'已跟进'})
  assert.ok(JSON.stringify(await api('/insights',learner)).includes('已跟进'))
  await api('/registration/3005',learner,{op:'makeup'})
  await api('/registration/3005',teacher,{op:'result',value:72,kind:'makeup',no:'20230201'})
  assert.equal(sql('SELECT original_score,result_score FROM xuejitai.t_exam WHERE batch_id=3005'),'55\t72')
  console.log('PASS: desk, support feedback and makeup')
  sql("INSERT INTO xuejitai.t_batch(id,course_id,class_id,semester_id,class_name,status,version) VALUES(9812345,2001,1001,'test-seat','并发班','empty',0)")
  const seat='/registration/9812345'
  await api(seat,teacher,{op:'capacity',value:1})
  const candidates=await Promise.all(['20230101','20230102'].map(login))
  const attempts=await Promise.all(candidates.map(token=>api(seat,token,{op:'join'},'POST',0)))
  assert.deepEqual(attempts.map(x=>x.status).sort(),[200,409])
  const seatsTaken=()=>sql('SELECT COUNT(*) FROM xuejitai.t_grade WHERE batch_id=9812345')
  assert.equal(seatsTaken(),'1')
  await api(seat,candidates[attempts.findIndex(x=>x.status===200)],{op:'drop'})
  assert.equal(seatsTaken(),'0')
  console.log('PASS: last seat 200/409, one enrollee, drop released seat')
  const ordinary=await login('T0012')
  await api('/status-changes',ordinary,undefined,'GET',403)
  sql("UPDATE xuejitai.t_user SET role='admin',token_version=COALESCE(token_version,0)+1 WHERE username='T0012'")
  await api('/status-changes',ordinary,undefined,'GET',401)
  const t=await login('T0012'), s=await login('20230101')
  const enrollment='/students/20230101/enrollment'
  const history='/status-changes?student=20230101&limit=1'
  const change={major:'数据科学',reason:'学籍核验'}
  await api(enrollment,s,change,'PATCH',403)
  await api(history,s,undefined,'GET',403)
  await api(enrollment,t,{...change,reason:''},'PATCH',400)
  assert.equal((await api(enrollment,t,change,'PATCH')).changed,1)
  const [record]=await api(history,t)
  assert.deepEqual([record.no,record.type,record.to,record.reason],['20230101','major',change.major,change.reason])
  assert.equal(sql("SELECT major FROM xuejitai.t_student WHERE student_no='20230101'"),change.major)
  console.log('PASS: PATCH enrollment, GET status-changes, required reason, student restrictions and SQL readback')
  const initial=await api(batch,t)
  assert.equal(initial.batch.version,7)
  const csv='XJT:2026-1,course:CS101,batch:3001\n学号,姓名,成绩\n20230101,李明,0\n20230102,王芳,\n'
  const report=await api(batch+'/grades/preview?version=7',t,csv)
  assert.equal(report.crossed,1)
  assert.equal(report.skipped,1)
  const submit=batch+'/grades/import?version=7'
  assert.equal((await api(submit,t,csv+'20230103,错名,98', 'POST',400)).code,'ROSTER_MISMATCH')
  assert.equal(snapshot(),'7\t88\tdraft')
  const auditCount=()=>Number(sql("SELECT COUNT(*) FROM xuejitai.t_change WHERE course_code='CS101' AND kind='score'"))
  const before=auditCount()
  assert.equal((await api(submit,t,csv)).changed,1)
  assert.equal(snapshot(),'8\t0\tdraft')
  assert.equal((await api(batch+'/grades/import?version=8',t,csv)).changed,0)
  assert.equal(sql("SELECT score FROM xuejitai.t_grade WHERE batch_id=3001 AND student_no='20230102'"),'76')
  assert.equal(auditCount(),before+1)
  assert.equal(await studentGrade(s),null)
  console.log('Preview, identity rejection, zero, blank, idempotency and hidden draft OK')
  const save=(score)=>api(batch+'/grades',t,{version:8,grades:[{no:'20230101',score}]},'PUT',0)
  const results=await Promise.all([save(65),save(69)])
  console.log('Concurrent writes',results)
  assert.deepEqual(results.map(r=>r.status).sort(),[200,409])
  assert.equal(results.find(r=>r.status===409).code,'VERSION_CONFLICT')
  const score=results[0].status===200?65:69
  assert.equal(snapshot(),'9\t'+score+'\tdraft')
  assert.equal(auditCount(),before+2)
  console.log('Exactly one committed audit row for the two concurrent requests')
  const missing=initial.grades.filter(g=>g.score===null).map(g=>({no:g.no,score:80}))
  await api(batch+'/grades',t,{version:9,grades:missing},'PUT')
  await api(batch+'/confirm',t,{version:10})
  assert.equal(await studentGrade(s),score)
  assert.equal((await api(submit,t,csv,'POST',403)).code,'CONFIRMED_LOCKED')
  await stop()
  await boot(false)
  assert.equal(snapshot(),'11\t'+score+'\tconfirmed')
  assert.equal(await studentGrade(await login('20230101')),score)
  console.log('PASS: published score after MySQL + application restart',score,'v11')
  const student=await login('20230101')
  assert.ok((await api('/desk',await login('20230201'))).items.some(x=>x.id===event.id && x.read))
  const reviewer=await login('T0012')
  const review=await api('/requests',student,{kind:'review',batch:'3001',reason:'复核'})
  const approve={state:'approved',answer:'核对通过'}
  await api('/requests/'+review.id+'/decision',reviewer,approve)
  assert.equal(await studentGrade(student),null)
  sql("UPDATE xuejitai.t_user SET role='teacher',token_version=token_version+1 WHERE username='T0012'")
  sql("INSERT INTO xuejitai.t_user(id,username,password,role,display_name,status) VALUES(9001,'T0099','123456','admin','审核人','active')")
  const owner=await login('T0012'), approver=await login('T0099')
  const revision=(await api(batch,owner)).batch.version
  const request=await api('/requests',owner,{kind:'publish',batch:'3001',reason:'重新送审'})
  await api(batch+'/confirm',owner,{version:revision},'POST',409)
  if (process.env.XJT_CHECK_UI === '1') {
    const {chromium}=createRequire(resolve('frontend-src/package.json'))('playwright')
    const browser=await chromium.launch({channel:process.env.XJT_BROWSER || undefined})
    try {
      const page=await browser.newPage()
      page.setDefaultTimeout(10000)
      await page.goto(new URL(base).origin)
      await page.getByPlaceholder('请输入登录名').fill('T0099')
      await page.getByPlaceholder('请输入口令').fill('123456')
      await page.locator('.login-submit').click()
      await page.getByRole('button',{name:'业务中心',exact:true}).click()
      const card=page.locator('dialog.center article').filter({hasText:'重新送审'})
      await card.locator('summary').click()
      await card.getByText('20230101 · '+score,{exact:true}).waitFor()
      await card.getByPlaceholder('填写处理意见').fill(approve.answer)
      const [decision]=await Promise.all([
        page.waitForResponse(r=>r.url()===base+'/requests/'+request.id+'/decision'),
        card.getByRole('button',{name:'通过',exact:true}).click()
      ])
      assert.equal(decision.status(),200)
      await card.getByText(/处理人 T0099 · 核对通过/).waitFor()
      console.log('PASS: administrator preview and approval in browser')
    } finally { await browser.close() }
  } else {
    await api('/requests/'+request.id+'/decision',approver,approve)
  }
  await api(batch+'/confirm',owner,{version:revision})
  assert.equal(await studentGrade(student),score)
  console.log('PASS: persisted read state, review, withdrawal, approval gate and republication')
} finally {
  if (existsSync(init)) unlinkSync(init)
  await stop()
  if(db?.exitCode===0) rmSync(data,{recursive:true,force:true})
  console.log('Logs:',dir)
}
