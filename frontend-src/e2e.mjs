// One isolated packaged app per run. No external URL or persistent database.
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { join } from 'node:path'
import { chromium } from 'playwright'
import { setTimeout as delay } from 'node:timers/promises'

const app = spawn(process.env.JAVA_EXE || 'java', ['-jar', process.argv[2] || 'app.jar',
  '--server.address=127.0.0.1', '--server.port=0', '--spring.profiles.active=h2',
  '--spring.datasource.url=jdbc:h2:mem:browser;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1'],
  { windowsHide: true, stdio: ['ignore','pipe','inherit'] })
let logs = '', browser
app.stdout.on('data', chunk => { logs += chunk })
const errors = []
async function evidence(locator, file) {
  if (process.env.XJT_EVIDENCE_DIR) {
    await locator.screenshot({path:join(process.env.XJT_EVIDENCE_DIR,file),animations:'disabled'})
  }
}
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
  // All writes below go only to this run's in-memory H2 database.
  async function support(user, width) {
    const p = await login(user, width)
    await button(p,'业务中心').click()
    await button(p,'分析与帮扶').click()
    await p.locator('.support .tools').waitFor()
    p.on('dialog', d => d.accept())
    return p
  }
  const targetCase = p => p.locator('[data-case="6080"]')
  async function openCase(p) {
    const head = targetCase(p).locator('.case-head')
    if (await head.getAttribute('aria-expanded') !== 'true') await head.click()
    await targetCase(p).locator('.detail').waitFor()
    assert.ok(await p.locator('dialog.center').evaluate(el=>el.scrollWidth<=el.clientWidth+1))
  }
  async function submitCase(p,label,route) {
    const [response] = await Promise.all([
      p.waitForResponse(r=>r.request().method()==='POST' && r.url().endsWith('/api/'+route)),
      button(targetCase(p),label).click()
    ])
    assert.equal(response.status(),200)
    await p.locator('.support[aria-busy=false]').waitFor()
  }
  const tutor = await support('T0012',1366)
  await tutor.getByLabel('搜索帮扶记录').fill('20230202')
  assert.equal(await tutor.locator('[data-case]').count(),1)
  await openCase(tutor)
  const card = targetCase(tutor)
  await button(card,'填入建议草稿').click()
  const plan = card.getByLabel('制定方案内容')
  assert.match(await plan.inputValue(),/48 分/)
  await plan.fill('复习网络分层，提交两道纠错题。')
  await submitCase(tutor,'制定方案','insights/6080')
  const learner = await support('20230202',390)
  await openCase(learner)
  await targetCase(learner).getByText(/复习网络分层/).waitFor()
  await targetCase(learner).getByLabel('提交反馈内容').fill('已完成纠错题。')
  await submitCase(learner,'提交反馈','insights/6080')
  await submitCase(learner,'报名补考','registration/3005')
  await targetCase(learner).getByText(/已报名 · 待录入/).waitFor()
  assert.equal(await learner.getByLabel('补考分数').count(),0)
  await button(tutor,'刷新记录').click()
  await tutor.getByLabel('帮扶状态').selectOption('pending')
  await card.getByLabel('补考分数').fill('78')
  await submitCase(tutor,'登记补考成绩','registration/3005')
  await tutor.getByLabel('帮扶状态').selectOption('results')
  await tutor.getByText('平均变化 +30 分').waitFor()
  await card.getByText(/48 → 78/).waitFor()
  await card.getByLabel('记录结果并结案内容').fill('复测通过，完成本轮跟进。')
  await submitCase(tutor,'记录结果并结案','insights/6080')
  await button(learner,'刷新记录').click()
  await targetCase(learner).getByText(/复测通过/).waitFor()
  await targetCase(learner).getByText(/48 → 78 分（\+30 分）/).waitFor()
  assert.equal(await targetCase(learner).locator('.points').innerText(),'48分')
  await learner.getByLabel('帮扶状态').selectOption('closed')
  assert.ok(await targetCase(learner).isVisible())
  assert.ok(await learner.locator('dialog.center').evaluate(el=>el.scrollWidth<=el.clientWidth+1))
  await tutor.close()
  await learner.close()
  console.log('PASS: teacher plan, mobile student reply and signup, makeup result, closure and original score')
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
  await preview(text.replace('王芳,76','王芳,101').replace('李明,69','李明,59'),200)
  await b.getByText(/请修正 1 条记录/).waitFor()
  assert.ok(await button(b,'写入 1 条草稿').isDisabled())
  assert.equal(await score(b).inputValue(),'69')
  await evidence(b.locator('.grade-review'),'csv-blocked.png')
  await preview(text.replace('李明,69','李明,59'),200)
  await button(b,'写入 1 条草稿').click()
  await b.waitForFunction(() => document.querySelector('tr[data-no="20230101"] .score-input')?.value === '59')
  await b.reload()
  assert.equal(await note(b).inputValue(),'复核通过')
  assert.equal(await score(b).inputValue(),'59')
  console.log('PASS: download, reject wrong semester, preview, import and retain remark')
  // Race a reviewed CSV against a second session. One collision, one zero and
  // one unchanged CSV row that must not overwrite the other session's edit.
  const points = (page, name) => page.getByLabel(name + ' 的分数', {exact:true})
  await a.reload()
  assert.equal(await score(a).inputValue(),'59')
  await button(b,'导入 CSV').click()
  await preview(text.replace('李明,69','李明,62').replace('王芳,76','王芳,0'),200)
  await score(a).fill('67')
  await points(a,'刘洋').fill('71')
  await save(a,200)
  const [stale] = await Promise.all([
    b.waitForResponse(r => r.url().includes('/grades/import?')),
    button(b,'写入 2 条草稿').click()
  ])
  assert.equal(stale.status(),409)
  await b.locator('.conflict-card').waitFor()
  assert.equal(await score(b).inputValue(),'62')
  assert.equal(await points(b,'王芳').inputValue(),'0')
  await button(b,'对比并合并').click()
  const decision = b.getByLabel('20230101 采用成绩')
  await decision.waitFor()
  assert.equal(await b.locator('.grade-review select').count(),1)
  assert.ok(await button(b,'应用选择').isDisabled())
  await evidence(b.locator('.grade-review'),'csv-merge.png')
  await decision.selectOption('local')
  await button(b,'应用选择').click()
  assert.equal(await points(b,'刘洋').inputValue(),'71')
  await a.reload()
  assert.equal(await score(a).inputValue(),'67')
  assert.equal(await points(a,'王芳').inputValue(),'76')
  await save(b,200)
  await b.reload()
  assert.equal(await score(b).inputValue(),'62')
  assert.equal(await points(b,'王芳').inputValue(),'0')
  assert.equal(await points(b,'刘洋').inputValue(),'71')
  assert.equal(await note(b).inputValue(),'复核通过')
  console.log('PASS: stale CSV, explicit choice, preserve zero and concurrent edits, manual save and reload')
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
  console.log('PASS: hidden draft, narrow student view and semester change')
  // The first session still has the pre-merge version. A rejected preview
  // must never turn unverified file contents into editable grades.
  await button(a,'导入 CSV').click()
  await a.locator('#grade-csv').setInputFiles({name:'old.csv',mimeType:'text/csv',buffer:Buffer.from(text)})
  const [early] = await Promise.all([
    a.waitForResponse(r => r.url().includes('/grades/preview?')),
    button(a,'预览并核对').click()
  ])
  assert.equal(early.status(),409)
  await a.getByText(/CSV 尚未预览或写入/).waitFor()
  assert.equal(await score(a).inputValue(),'67')
  await button(a,'刷新为最新版本').click()
  await a.waitForFunction(() => document.querySelector('tr[data-no="20230101"] .score-input')?.value === '62')
  assert.equal(await points(a,'王芳').inputValue(),'0')
  assert.ok(await button(a,'保存草稿').isDisabled())
  console.log('PASS: stale preview cannot create unvalidated drafts')

  const publish = button(b.locator('.ledger-actions'),'确认并公布')
  await publish.click()
  await b.getByRole('heading',{name:'无法最终确认'}).waitFor()
  await button(b,'返回修改').click()
  await points(b,'陈静').fill('80')
  await points(b,'孙悦').fill('60')
  await publish.click()
  await button(b,'再检查一遍').click()
  assert.ok(await score(b).isEditable())
  await publish.click()
  const [saved, confirmed] = await Promise.all([
    b.waitForResponse(r => r.request().method()==='PUT' && r.url().endsWith('/grades')),
    b.waitForResponse(r => r.url().endsWith('/confirm')),
    button(b.locator('dialog'),'确认并公布').click()
  ])
  assert.equal(saved.status(),200)
  assert.equal(confirmed.status(),200)
  await button(b,'退回草稿').waitFor()
  await b.reload()
  assert.ok(!await score(b).isEditable())
  assert.ok(!await note(b).isEditable())
  assert.equal(await button(b,'导入 CSV').count(),0)
  await mobile.reload()
  await semester.selectOption('2026-1')
  await course.getByText('已公布',{exact:true}).waitFor()
  assert.match(await course.locator('summary strong').innerText(),/^62\s*分$/)
  await evidence(course.locator('summary'),'csv-published.png')
  const [published] = await Promise.all([mobile.waitForEvent('download'),button(mobile,'导出成绩单').click()])
  const lines = (await readFile(await published.path(),'utf8')).trimEnd().split(/\r?\n/).slice(1)
  assert.ok(lines.some(line => line.startsWith('20230101,李明,') && line.includes(',CS101,') && line.includes(',62,') && line.endsWith(',已公布')))
  assert.ok(lines.every(line => line.startsWith('20230101,李明,')))
  assert.deepEqual(errors,[])
  console.log('PASS: block missing, cancel, save and publish, locked grades, student screen and transcript')
} finally {
  try { await browser?.close() } finally {
    if (app.exitCode === null && !app.signalCode) {
      const stopped = once(app,'exit')
      app.kill()
      await stopped
    }
  }
}
