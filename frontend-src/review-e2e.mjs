import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { mkdtemp, writeFile, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'

const folder = await mkdtemp(join(tmpdir(), 'xjt-review-'))
const seed = join(folder, 'review.sql')
const database = join(folder, 'sample').replaceAll('\\','/')
let server, browser, url
const errors = []
async function start(initial) {
  const args = ['-jar',process.argv[2] || 'app.jar','--server.address=127.0.0.1','--server.port=0',
    '--spring.profiles.active=h2',
    '--spring.datasource.url=jdbc:h2:file:'+database+';MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;WRITE_DELAY=0']
  if (initial) args.push('--spring.sql.init.data-locations=classpath:data-h2.sql,' + pathToFileURL(seed).href)
  server = spawn('java',args,{windowsHide:true,stdio:['ignore','pipe','inherit']})
  let logs = ''
  server.stdout.on('data', data => { logs += data })
  for(let i=0;i<120 && !logs.includes('Tomcat started on port(s):') && server.exitCode===null;i++) await delay(500)
  const port = logs.match(/Tomcat started on port\(s\): (\d+)/)?.[1]
  assert.ok(port,logs.slice(-1500))
  url = 'http://127.0.0.1:'+port
}
async function stop(){
  if (server?.exitCode === null && !server.signalCode) {
    const stopped = once(server,'exit')
    server.kill()
    await stopped
  }
}
async function login(username){
  const page = await browser.newPage()
  page.setDefaultTimeout(12000)
  page.on('pageerror',err=>errors.push(err.message))
  await page.goto(url)
  await page.getByPlaceholder('请输入登录名').fill(username)
  await page.getByPlaceholder('请输入口令').fill('123456')
  await page.locator('.login-submit').click()
  await page.waitForURL(username.startsWith('T') ? /teacher-home/ : /my-grades/)
  return page
}
const course = page => page.locator('details[data-course="3001"]')
async function check(page,value){
  assert.equal(parseInt(await course(page).locator('summary strong').innerText(),10),value)
}
try {
  await writeFile(seed,`
    insert into t_user(id,username,password,role,display_name,status)
      values(9001,'T0099','123456','admin','审核人','active');
    update t_grade set score=80 where batch_id=3001 and score is null;
    update t_batch set status='confirmed' where id=3001;
  `)
  await start(true)
  browser = await chromium.launch({channel:process.env.XJT_BROWSER || undefined})
  const student = await login('20230101')
  const peer = await login('20230102')
  await check(student,88)
  await check(peer,76)
  await course(student).locator('summary').click()
  await course(student).getByText('申请复核').click()
  await student.locator('textarea').fill('请核对这门课程的卷面分数')
  await student.getByText('提交申请',{exact:true}).click()
  await course(student).getByText('待教师处理').waitFor()
  const teacher = await login('T0012')
  await teacher.locator('.pg-group').filter({hasText:'CS101'}).getByText('计算机2101',{exact:true}).first().click()
  const card = teacher.locator('#reviews .list-card').filter({hasText:'20230101'})
  await card.getByPlaceholder('0–100').fill('77')
  await card.getByPlaceholder('请说明依据与处理结果').fill('已核对卷面，建议更正为77分')
  await card.getByText('提交更正审核').click()
  await card.waitFor({state:'hidden'})
  await student.reload()
  await peer.reload()
  await check(student,88)
  await check(peer,76)
  await student.getByText('更正待审核 · 原成绩有效').last().waitFor()
  assert.ok(!(await student.locator('body').innerText()).includes('建议更正为77分'))
  console.log('PASS: pending correction keeps 88 and 76 visible')
  await stop()
  await start(false)
  async function prepareApproval() {
    const admin = await login('T0099')
    await admin.getByRole('button',{name:'业务中心'}).click()
    const request = admin.locator('article').filter({hasText:'成绩更正审核'})
    await request.getByText('拟更正 77',{exact:false}).waitFor()
    await request.getByPlaceholder('填写处理意见').fill('依据已核对')
    admin.once('dialog',dialog=>dialog.accept())
    return async () => {
      const [result] = await Promise.all([
        admin.waitForResponse(r=>r.url().endsWith('/decision')),
        request.getByText('批准并公布').click()
      ])
      return result.status()
    }
  }
  const first = await prepareApproval()
  const second = await prepareApproval()
  const results = await Promise.all([first(), second()])
  assert.deepEqual(results.sort(), [200,409])
  console.log('PASS: only one of two concurrent approvals succeeded')
  await stop()
  await start(false)
  await check(await login('20230101'),77)
  await check(await login('20230102'),76)
  assert.deepEqual(errors,[])
  console.log('PASS: approval persisted across restarts, 77 and 76 visible')
} finally {
  await browser?.close()
  await stop()
  await rm(folder,{recursive:true,force:true})
}