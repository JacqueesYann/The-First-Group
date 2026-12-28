// One isolated packaged app per run. No external URL or persistent database.
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { chromium } from 'playwright'
import { setTimeout as delay } from 'node:timers/promises'

const app = spawn(process.env.JAVA_EXE || 'java', ['-jar', process.argv[2] || 'app.jar',
  '--server.address=127.0.0.1', '--server.port=0', '--spring.profiles.active=h2',
  '--spring.datasource.url=jdbc:h2:mem:browser;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1'],
  { windowsHide: true, stdio: ['ignore','pipe','inherit'] })
let logs = '', browser
app.stdout.on('data', chunk => { logs += chunk })
const errors = []
try {
  for (let i=0; i<120 && !logs.includes('Tomcat started on port(s):'); i++) {
    if (app.exitCode !== null) break
    await delay(500)
  }
  const port = logs.match(/Tomcat started on port\(s\): (\d+)/)?.[1]
  assert.ok(port, logs.slice(-1200))
  const url = 'http://127.0.0.1:' + port
  browser = await chromium.launch({ channel: process.env.XJT_BROWSER || undefined })
  const summaries = new Map()
  async function login(user, width = 1366) {
    const page = await browser.newPage({ viewport:{width,height:850} })
    page.setDefaultTimeout(9000)
    page.on('pageerror', err => errors.push(err.message))
    page.on('response', async response => {
      const resource = new URL(response.url())
      if (resource.pathname === '/api/student/grades' && response.ok()) {
        summaries.set(resource.searchParams.get('semester'), (await response.json()).data.summary)
      }
    })
    await page.goto(url)
    await page.getByPlaceholder('请输入登录名').fill(user)
    await page.getByPlaceholder('请输入口令').fill('123456')
    await page.locator('.login-submit').click()
    await page.waitForURL(user === 'T0012' ? /teacher-home/ : /my-grades/)
    return page
  }
  const row = page => page.locator('tr[data-no="20230101"]')
  const note = page => row(page).locator('.remark-input')
  const score = page => row(page).locator('.score-input')
  const button = (page,name) => page.getByRole('button',{name,exact:true})
  async function workspace() {
    const p = await login('T0012')
    await p.locator('.pg-group').filter({hasText:'CS101'}).getByText('计算机2101',{exact:true}).first().click()
    await note(p).waitFor()
    return p
  }
  async function save(p,status) {
    const [res] = await Promise.all([p.waitForResponse(r => r.request().method()==='PUT' && r.url().endsWith('/grades')),
      button(p,'保存草稿').click()])
    assert.equal(res.status(), status)
  }
  for (const [user,width] of [['T0012',1366],['20230101',390]]) {
    const p = await login(user,width)
    await button(p,'业务中心').click()
    await p.getByRole('heading',{name:'发起申请'}).waitFor()
    for (const [tab,route] of [['选课与考试','registration'],['分析与帮扶','insights']]) {
      const [response] = await Promise.all([p.waitForResponse(r=>r.url().endsWith('/api/'+route)),button(p,tab).click()])
      assert.equal(response.status(),200)
    }
    await p.getByRole('heading',{name:'学业预警与帮扶'}).waitFor()
    assert.ok(await p.locator('dialog.center').evaluate(el=>el.scrollWidth<=el.clientWidth+1))
    await p.close()
  }
  console.log('PASS: teacher and mobile student business center')
  // Each login creates a separate browser context with independent local storage.
  async function notifications(user) {
    const p = await login(user)
    const [response] = await Promise.all([
      p.waitForResponse(r => new URL(r.url()).pathname === '/api/desk'),
      button(p,'通知').click()
    ])
    assert.equal(response.status(),200)
    const items = (await response.json()).data.items
    assert.ok(items.length > 0)
    await p.locator('.notif-item').first().waitFor()
    return {p, items}
  }
  const first = await notifications('20230201')
  assert.ok(first.items.some(x => !x.read))
  const [read] = await Promise.all([
    first.p.waitForResponse(r => r.url().endsWith('/api/desk/read')),
    button(first.p,'全部已读').click()
  ])
  assert.equal(read.status(),200)
  await first.p.close()
  const second = await notifications('20230201')
  assert.deepEqual(second.items.map(x=>x.id).sort(), first.items.map(x=>x.id).sort())
  assert.ok(second.items.every(x => x.read))
  await second.p.locator('.notif-item.read').first().waitFor()
  await second.p.close()
  const other = await notifications('20230202')
  assert.ok(other.items.some(x => first.items.some(y => y.id === x.id)))
  assert.ok(other.items.every(x => !x.read))
  await other.p.close()
  console.log('PASS: notification read state in fresh context and separate account')
  const mentor = await login('T0012'), pupil = await login('20230201',390)
  async function followUp(page,action,note) {
    await button(page,'业务中心').click()
    await button(page,'分析与帮扶').click()
    const card = page.locator('dialog.center article').filter({hasText:'20230201'})
    await card.getByPlaceholder('填写跟进内容').fill(note)
    await button(card,action).click()
    await card.getByText(note,{exact:false}).waitFor()
    await button(page,'关闭').click()
  }
  await followUp(mentor,'制定方案','练习网络配置')
  await followUp(pupil,'提交反馈','已完成练习')
  await followUp(mentor,'记录结果并结案','复查合格')
  await button(pupil,'业务中心').click()
  await button(pupil,'申请审批').click()
  await pupil.getByLabel('课程批次').selectOption('3005')
  await pupil.getByPlaceholder('申请说明').fill('核对网络成绩')
  await button(pupil,'提交').click()
  await pupil.getByText(/20230201 · 核对网络成绩/).waitFor()
  await button(mentor,'业务中心').click()
  await button(mentor,'申请审批').click()
  const review = mentor.locator('dialog.center article').filter({hasText:'核对网络成绩'})
  await review.getByPlaceholder('填写处理意见').fill('同意复核')
  mentor.once('dialog',d=>d.accept())
  await button(review,'通过').click()
  await review.getByText(/处理人 T0012 · 同意复核/).waitFor()
  await button(pupil,'关闭').click()
  await button(pupil,'业务中心').click()
  await pupil.getByText(/处理人 T0012 · 同意复核/).waitFor()
  await mentor.close()
  await pupil.close()
  console.log('PASS: support plan, student feedback, closure and mobile review decision')
  const a = await workspace(), b = await workspace()
  await note(a).fill('第一次核验')
  await save(a,200)
  await note(b).fill('复核通过')
  await score(b).fill('69')
  await save(b,409)
  await button(b,'对比并合并').click()
  await b.getByLabel('20230101 采用备注').selectOption('local')
  await button(b,'应用选择').click()
  await save(b,200)
  await b.reload()
  assert.equal(await note(b).inputValue(),'复核通过')
  assert.equal(await score(b).inputValue(),'69')
  console.log('PASS: two teachers, 409, remark choice, independent score, reload')
  const download = b.waitForEvent('download')
  await button(b,'导出 CSV').click()
  const csv = await (await download).path()
  const { readFile } = await import('node:fs/promises')
  const text = await readFile(csv,'utf8')
  assert.ok(text.includes('XJT:2026-1,course:CS101,batch:3001'))
  await button(b,'导入 CSV').click()
  async function preview(contents,status) {
    await b.locator('#grade-csv').setInputFiles({name:'grades.csv',mimeType:'text/csv',buffer:Buffer.from(contents)})
    const [res] = await Promise.all([b.waitForResponse(r => r.url().includes('/grades/preview')),button(b,'预览并核对').click()])
    assert.equal(res.status(),status)
  }
  await preview(text.replace('2026-1','2025-2'),400)
  await preview(text.replace('李明,69','李明,59'),200)
  await button(b,'写入 1 条草稿').click()
  await b.waitForFunction(() => document.querySelector('tr[data-no="20230101"] .score-input')?.value === '59')
  await b.reload()
  assert.equal(await note(b).inputValue(),'复核通过')
  assert.equal(await score(b).inputValue(),'59')
  console.log('PASS: download, reject wrong semester, preview, import and retain remark')
  const mobile = await login('20230101',390)
  const semester = mobile.getByLabel('成绩学期')
  const course = mobile.locator('.course-list details').filter({hasText:'CS101'}).first()
  assert.match(await course.innerText(),/未公布|待公布/)
  assert.ok(!(await mobile.locator('body').innerText()).includes('复核通过'))
  async function checkSummary() {
    const summary = summaries.get(await semester.inputValue())
    assert.ok(summary)
    assert.equal(await mobile.locator('.gpa-line b').innerText(), summary.gpa == null ? '—' : Number(summary.gpa).toFixed(2))
    if (summary.classAvg == null) assert.equal(await mobile.locator('.compare-line').count(), 0)
  }
  await checkSummary()
  await semester.selectOption('2025-2')
  await checkSummary()
  assert.equal(await semester.inputValue(),'2025-2')
  assert.ok(await mobile.locator('.course-list details').count() > 0)
  assert.ok(await mobile.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  const [, transcript] = await Promise.all([
    mobile.waitForResponse(r => r.url().endsWith('/api/student/transcript.csv'))
      .then(r => assert.equal(r.status(), 200)),
    mobile.waitForEvent('download'), button(mobile, '导出成绩单').click()
  ])
  assert.equal(transcript.suggestedFilename(), '学绩台_成绩单_20230101.csv')
  const records = (await readFile(await transcript.path(), 'utf8')).trimEnd().split(/\r?\n/).slice(1)
  assert.ok(records.every(line => line.startsWith('20230101,李明,')))
  assert.ok(records.some(line => line.includes(',SE301,') && line.endsWith(',86,3,良,已公布')))
  assert.ok(records.some(line => line.includes(',CS101,') && line.endsWith(',,,未公布,未公布')))
  console.log('PASS: downloaded transcript contains historical grade and hides current draft')
  assert.deepEqual(errors,[])
  console.log('PASS: hidden draft, narrow student view and semester change')
} finally {
  try { await browser?.close() } finally {
    if (app.exitCode === null && !app.signalCode) {
      const stopped = once(app,'exit')
      app.kill()
      await stopped
    }
  }
}
