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
  const gradesResponse = (page, semester) => page.waitForResponse(response => {
    const resource = new URL(response.url())
    return response.ok() && resource.pathname === '/api/student/grades' &&
      (semester === undefined || resource.searchParams.get('semester') === semester)
  })
  async function login(user, width = 1366) {
    const page = await browser.newPage({ viewport:{width,height:850} })
    page.setDefaultTimeout(9000)
    page.on('pageerror', err => errors.push(err.message))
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
  async function checkLayout(page, name, dialog = false) {
    const dimensions = [[1920,1080],[1440,900],[1280,800],[1024,768],[768,1024],[390,844]]
    const initial = page.viewportSize()
    for (const [width,height] of dimensions) {
      await page.setViewportSize({width,height})
      await page.evaluate(() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve))))
      const issues = await page.evaluate(inDialog => {
        const selectors = inDialog ? ['dialog.center','.center .content'] : ['.topbar','main']
        return selectors.flatMap(selector => [...document.querySelectorAll(selector)].filter(el => {
          const rect = el.getBoundingClientRect()
          return rect.left < -1 || rect.right > innerWidth+1 || el.scrollWidth>el.clientWidth+1 ||
            (inDialog && (rect.top < -1 || rect.bottom > innerHeight+1))
        }).map(el => [selector, el.clientWidth, el.scrollWidth]))
      },dialog)
      if (process.env.XJT_CAPTURE && [390,1280].includes(width)) {
        await page.screenshot({path:'target/'+name+'-'+width+'.png'})
      }
      assert.deepEqual(issues,[],name+' '+width+' '+JSON.stringify(issues))
    }
    await page.setViewportSize(initial)
  }

  for (const [user,width] of [['T0012',1366],['20230101',390]]) {
    const p = await login(user,width)
    await checkLayout(p,user)
    await button(p,'业务中心').click()
    await p.getByRole('heading',{name:'发起申请'}).waitFor()
    await button(p,'已结束').click()
    assert.equal(await button(p,'已结束').getAttribute('aria-pressed'),'true')
    await checkLayout(p,user+'-requests',true)
    if (user === 'T0012') {
      await button(p,'全部').click()
      await p.getByRole('combobox',{name:/课程批次/}).selectOption('3002')
      await p.getByLabel('申请说明').fill('请审核计算机2102成绩')
      const [created] = await Promise.all([
        p.waitForResponse(r => r.url().endsWith('/api/requests') && r.request().method()==='POST'),
        button(p,'提交').click()
      ])
      assert.equal(created.status(),200)
      await button(p,'进行中 1').click()
      await p.locator('dialog.center article').filter({hasText:'请审核计算机2102成绩'}).waitFor()
    }
    for (const [tab,route] of [['选课与考试','registration'],['分析与帮扶','insights']]) {
      const [response] = await Promise.all([p.waitForResponse(r=>r.url().endsWith('/api/'+route)),button(p,tab).click()])
      assert.equal(response.status(),200)
      await p.locator('.center .content h3').first().waitFor()
      await checkLayout(p,user+'-'+route,true)
      if (user === 'T0012' && route === 'registration') {
        const capacity = p.locator('dialog.center article').filter({hasText:'数据结构 · 计算机2101'})
        await capacity.getByPlaceholder('总名额').fill('12')
        const [updated] = await Promise.all([
          p.waitForResponse(r => r.url().endsWith('/api/registration/3001')),
          capacity.getByText('设置名额').click()
        ])
        assert.equal(updated.status(),200)
        await capacity.getByText(/总名额 12/).waitFor()
      }
    }
    await p.getByRole('heading',{name:'学业预警与帮扶'}).waitFor()
    await p.keyboard.press('Escape')
    await p.locator('dialog.center').waitFor({state:'hidden'})
    assert.equal(await button(p,'业务中心').evaluate(el => document.activeElement === el),true)
    if (user === 'T0012') {
      await p.locator('.sidebar .nav-item').filter({hasText:'班级与学生'}).click()
      await p.getByLabel('搜索班级',{exact:true}).fill('计算机2101')
      await p.locator('.class-option').filter({hasText:'计算机2101'}).first().click()
      await p.getByLabel('按学号或姓名搜索').fill('20230101')
      await p.locator('tbody tr').filter({hasText:'20230101'}).first().waitFor()
      await checkLayout(p,'classes')
      await p.locator('.sidebar .nav-item').filter({hasText:'我的课程'}).click()
      await p.getByLabel('搜索课程名称、代码或班级').fill('CS101')
      await p.locator('.course-card').filter({hasText:'CS101'}).first().waitFor()
      await checkLayout(p,'courses')
    }
    await p.close()
  }
  console.log('PASS: six viewport sizes, class and course search, teacher and student business center')
  const a = await workspace(), b = await workspace()
  await checkLayout(a,'workspace')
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
    return (await res.json()).data
  }
  await preview(text.replace('2026-1','2025-2'),400)
  await b.getByRole('alert').filter({ hasText: '批次标识' }).waitFor()

  const broken = text.replace('李明,69','李明,0').trimEnd() +
    '\r\n20230101,李明,85\r\nabc,测试,80\r\n20230102,王芳\r\n'
  await preview(broken,200)
  const csvDialog = b.getByRole('dialog', { name: '导入成绩 CSV' })
  await csvDialog.getByText('请修正 3 条记录后重新选文件，尚未写入').waitFor()
  for (const reason of ['重复','学号无效','必须恰有三列']) {
    await csvDialog.getByText(reason, { exact: false }).waitFor()
  }
  const [report] = await Promise.all([b.waitForEvent('download'),button(b,'下载错误报告').click()])
  const reportText = await readFile(await report.path(),'utf8')
  assert.equal(reportText.trim().split(/\r?\n/).length,4)
  assert.match(reportText,/学号无效/)
  assert.equal(await button(b,'写入 1 条草稿').isDisabled(), true)
  await a.reload()
  assert.equal(await score(a).inputValue(), '69')

  const zeroPreview = await preview(text.replace('李明,69','李明,0'),200)
  const zeroRow = csvDialog.getByRole('row').filter({ hasText: '20230101' })
  await zeroRow.getByRole('cell', { name: '0', exact: true }).waitFor()

  const corrected = await preview(text.replace('李明,69','李明,59').replace('王芳,76','王芳,'),200)
  assert.equal(corrected.skipped, zeroPreview.skipped + 1)
  await csvDialog.getByRole('status').filter({ hasText: '空分跳过 ' + corrected.skipped }).waitFor()
  await csvDialog.getByRole('status').filter({ hasText: '跨及格线 1' }).waitFor()
  const previewRow = csvDialog.getByRole('row').filter({ hasText: '20230101' })
  assert.deepEqual((await previewRow.getByRole('cell').allTextContents()).slice(2), ['69','59','转不及格'])
  await b.getByLabel('只看跨及格线或零分（不影响导入范围）').check()
  assert.equal(await previewRow.count(), 1)
  await button(b,'写入 1 条草稿').click()
  await b.waitForFunction(() => document.querySelector('tr[data-no="20230101"] .score-input')?.value === '59')
  await b.reload()
  assert.equal(await note(b).inputValue(),'复核通过')
  assert.equal(await score(b).inputValue(),'59')
  assert.equal(await b.locator('tr[data-no="20230102"] .score-input').inputValue(),'76')
  console.log('PASS: CSV preview reports all row errors, blocks import, flags threshold changes and preserves blank rows and remarks')
  await button(b,'版本历史').click()
  await b.getByLabel('历史版本').selectOption({index:1})
  const history = b.getByRole('dialog',{name:'成绩版本对比'})
  const diff = history.locator('tbody tr').filter({hasText:'20230101'})
  await diff.getByText('69',{exact:false}).waitFor()
  await button(b,'恢复为草稿').click()
  await button(b,'确认生成新草稿').click()
  await history.waitFor({state:'hidden'})
  await b.reload()
  assert.equal(await score(b).inputValue(),'69')
  assert.equal(await note(b).inputValue(),'复核通过')
  console.log('PASS: downloaded CSV error report, corrected reimport and draft history restore after reload')
  await Promise.all([a.close(), b.close()])
  const mobile = await login('20230101',390)
  const semester = mobile.getByLabel('成绩学期')
  const course = mobile.locator('.course-list details').filter({hasText:'CS101'}).first()
  assert.match(await course.innerText(),/未公布|待公布/)
  assert.ok(!(await mobile.locator('body').innerText()).includes('复核通过'))
  async function checkSummary(response) {
    const { summary } = (await response.json()).data
    const gpa = summary.gpa == null ? '—' : Number(summary.gpa).toFixed(2)
    await mobile.locator('.gpa-line b').filter({ hasText: gpa }).waitFor()
    if (summary.classAvg == null) assert.equal(await mobile.locator('.compare-line').count(), 0)
  }
  const [currentGrades, historicalGrades] = await Promise.all([
    gradesResponse(mobile,'2026-1'), gradesResponse(mobile,'2025-2'), mobile.reload()
  ])
  await checkSummary(currentGrades)
  await semester.selectOption('2025-2')
  await checkSummary(historicalGrades)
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
  assert.equal(errors.length, 0, errors.join('\n'))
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
