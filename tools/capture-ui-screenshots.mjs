// 采集 API 模式下的真实 UI 截图，写入 docs/images/ui/。
// 隔离内存/文件 H2 实例，不接触真实业务数据；复跑方式见 docs/ui-screenshot-guide.md。
import assert from 'node:assert/strict'
import { spawn, execFileSync } from 'node:child_process'
import { existsSync, mkdirSync, readdirSync, rmSync, statSync } from 'node:fs'
import { createRequire } from 'node:module'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { setTimeout as delay } from 'node:timers/promises'

const require = createRequire(import.meta.url)
const { chromium } = require('../frontend-src/node_modules/playwright')
const root = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const outDir = join(root, 'docs', 'images', 'ui')
const jar = resolve(root, process.argv[2] || 'app.jar')
const h2Dir = join(process.env.USERPROFILE || process.env.HOME, '.m2', 'repository', 'com', 'h2database', 'h2')
const h2Jar = process.env.H2_JAR || (existsSync(h2Dir)
  ? readdirSync(h2Dir).map(v => join(h2Dir, v, `h2-${v}.jar`)).filter(existsSync).sort().pop()
  : '')
const dbBase = join(root, 'target', 'ui-capture-db')
const dbUrl = `jdbc:h2:file:${dbBase.replace(/\\/g, '/')};MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;AUTO_SERVER=TRUE;DB_CLOSE_DELAY=-1`
mkdirSync(outDir, { recursive: true })
rmSync(dbBase + '.mv.db', { force: true })
rmSync(dbBase + '.trace.db', { force: true })

const app = spawn(process.env.JAVA_EXE || 'java', [ '-jar', jar,
  '--server.address=127.0.0.1', '--server.port=0', '--spring.profiles.active=h2',
  `--spring.datasource.url=${dbUrl}` ], { windowsHide: true, stdio: ['ignore', 'pipe', 'inherit'] })
let logs = '', browser
app.stdout.on('data', chunk => { logs += chunk })
const results = []
const button = (page, name) => page.getByRole('button', { name, exact: true })

function sql(statement) {
  execFileSync(process.env.JAVA_EXE || 'java', [ '-cp', h2Jar, 'org.h2.tools.Shell',
    '-url', dbUrl, '-user', 'sa', '-password', '', '-sql', statement ], { stdio: 'pipe' })
}

async function snap(page, name, opts = {}) {
  const { closeToasts = true, ...shotOpts } = opts
  if (closeToasts) await page.locator('.toast .close').evaluateAll(els => els.forEach(e => e.click())).catch(() => {})
  await page.waitForLoadState('networkidle').catch(() => {})
  await delay(350)
  const path = join(outDir, name)
  await page.screenshot({ path, fullPage: false, ...shotOpts })
  const kb = Math.round(statSync(path).size / 1024)
  results.push([name, kb])
  console.log(`OK ${name} (${kb} KB)`)
}

async function capture(label, name, fn) {
  try {
    await fn()
    console.log(`  · ${label}`)
  } catch (error) {
    console.error(`FAIL ${name}: ${error.message}`)
    results.push([name, -1])
  }
}

async function login(user, width = 1440, height = 900) {
  const page = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: 1, reducedMotion: 'reduce' })
  page.setDefaultTimeout(12000)
  await page.goto(url)
  await page.getByPlaceholder('请输入登录名').fill(user)
  await page.getByPlaceholder('请输入口令').fill('123456')
  await page.locator('.login-submit').click()
  if (user === '20230102') await page.getByRole('heading', { name: '修改初始口令' }).waitFor()
  else await page.waitForURL(user === '20230101' ? /my-grades/ : /teacher-home/)
  return page
}

async function workspace(page, course, klass) {
  await page.locator('.pg-group').filter({ hasText: course }).getByText(klass, { exact: true }).first().click()
  await page.locator('tr[data-no] .score-input').first().waitFor()
}

let url
try {
  for (let i = 0; i < 120 && !logs.includes('Tomcat started on port(s):'); i++) {
    if (app.exitCode !== null) break
    await delay(500)
  }
  const port = logs.match(/Tomcat started on port\(s\): (\d+)/)?.[1]
  assert.ok(port, logs.slice(-1200))
  url = 'http://127.0.0.1:' + port
  assert.ok(existsSync(h2Jar), '缺少 H2 驱动: ' + h2Jar)
  sql("UPDATE t_user SET must_change_password = 1 WHERE username = '20230102'")
  browser = await chromium.launch({ channel: process.env.XJT_BROWSER || undefined })

  // 01 登录页默认态
  const guest = await browser.newPage({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1, reducedMotion: 'reduce' })
  await guest.goto(url)
  await guest.locator('.login-submit').waitFor()
  await capture('登录页默认态', '01-login-default.png', () => snap(guest, '01-login-default.png'))
  await guest.close()

  // 02 首次登录强制改密（种子学生 20230102 由脚本临时标记初始口令）
  const mustChange = await login('20230102')
  await capture('首次登录强制改密', '02-login-must-change.png', () => snap(mustChange, '02-login-must-change.png'))
  await mustChange.close()

  // 03 教师首页
  const teacher = await login('T0012')
  await teacher.locator('h1.page-title').waitFor()
  await capture('教师首页', '03-teacher-home-overview.png', () => snap(teacher, '03-teacher-home-overview.png'))

  // 04 我的课程与批次
  await teacher.getByRole('button', { name: '进入我的课程' }).click()
  await teacher.getByRole('heading', { name: '我的课程' }).waitFor()
  await capture('我的课程与批次', '04-courses-list.png', () => snap(teacher, '04-courses-list.png'))

  // 回到教师首页进入 CS101 × 计算机2101 草稿批次
  await teacher.getByRole('link', { name: '首页' }).click().catch(() => {})
  if (!teacher.url().includes('teacher-home')) await teacher.goto(url + '/#/teacher-home')
  await workspace(teacher, 'CS101', '计算机2101')
  const row = teacher.locator('tr[data-no="20230101"]')
  await row.locator('.remark-input').fill('复核通过')
  await button(teacher, '保存草稿').click()
  await teacher.waitForFunction(() => !document.body.innerText.includes('保存中'))
  await capture('课程工作台成绩录入（草稿）', '05-workspace-grade-draft.png', () => snap(teacher, '05-workspace-grade-draft.png'))

  // 06 CSV 导入预览与核对（仅预览，不写入）
  const download = teacher.waitForEvent('download')
  await button(teacher, '导出 CSV').click()
  const csv = await (await download).path()
  const { readFile } = await import('node:fs/promises')
  const csvText = await readFile(csv, 'utf8')
  await button(teacher, '导入 CSV').click()
  const changedCsv = csvText.replace('20230104,刘洋,55', '20230104,刘洋,60')
  await teacher.locator('#grade-csv').setInputFiles({ name: 'grades.csv', mimeType: 'text/csv', buffer: Buffer.from(changedCsv) })
  await button(teacher, '预览并核对').click()
  await teacher.getByRole('dialog').waitFor()
  await capture('CSV 导入预览与核对', '06-workspace-csv-preview.png', () => snap(teacher, '06-workspace-csv-preview.png'))
  await teacher.locator('.dialog-close').first().click().catch(() => {})

  // 07 并发冲突对比并合并（两个独立会话）
  const a = await login('T0012')
  const other = await login('T0012')
  await workspace(a, 'CS101', '计算机2101')
  await workspace(other, 'CS101', '计算机2101')
  await a.locator('tr[data-no="20230101"] .remark-input').fill('窗口 A 备注')
  await button(a, '保存草稿').click()
  await other.locator('tr[data-no="20230101"] .remark-input').fill('窗口 B 备注')
  await button(other, '保存草稿').click()
  await other.getByRole('button', { name: '对比并合并' }).waitFor()
  await button(other, '对比并合并').click()
  await other.getByRole('dialog').waitFor()
  await capture('并发冲突对比并合并', '07-workspace-conflict-merge.png', () => snap(other, '07-workspace-conflict-merge.png'))
  await a.close()
  await other.close()

  // 08 已确认批次（CS102 × 计算机2102）
  await teacher.goto(url + '/#/teacher-home')
  await teacher.locator('.pg-group').first().waitFor()
  await workspace(teacher, 'CS102', '计算机2102')
  await capture('已确认公布与退回草稿', '08-workspace-confirmed.png', () => snap(teacher, '08-workspace-confirmed.png'))

  // 09 课程统计与分数段
  await teacher.getByRole('button', { name: '课程统计' }).click()
  await teacher.locator('[aria-label="课程统计表"]').waitFor()
  await capture('课程统计与分数段', '09-workspace-stats.png', () => snap(teacher, '09-workspace-stats.png'))

  // 10 班级与学生（临时授予管理员角色，含学籍档案抽屉）
  await teacher.close()
  sql("UPDATE t_user SET role = 'admin' WHERE username = 'T0012'")
  const admin = await login('T0012')
  await admin.locator('.nav-item').filter({ hasText: '班级与学生' }).click()
  await admin.getByRole('heading', { name: '班级与学生' }).waitFor()
  await admin.locator('.class-option').filter({ hasText: '计算机2101' }).first().click().catch(() => {})
  await capture('班级与学生、学籍异动记录', '10-classes-students.png', () => snap(admin, '10-classes-students.png'))
  await admin.close()

  // 11 学生「我的成绩」桌面端
  const student = await login('20230101')
  await student.getByRole('heading', { name: '课程成绩' }).waitFor()
  await capture('我的成绩桌面端', '11-my-grades-desktop.png', () => snap(student, '11-my-grades-desktop.png'))

  // 13 学生成绩复核申请与状态（隔离库预置一条 pending 申请以展示状态与理由）
  sql("INSERT INTO t_grade_review (id, student_no, student_name, course_code, course_name, batch_id, klass_name, semester_id, score_before, reason, status, created_at) VALUES (9001, '20230101', '李明', 'CS201', '数据库原理', 3001, '计算机2101', '2026-1', 55, '请核对本次考试成绩统计口径，谢谢老师。', 'pending', '2026-12-25 12:00:00')")
  await student.reload()
  await student.locator('section[aria-label="成绩复核申请"]').scrollIntoViewIfNeeded()
  await capture('学生成绩复核申请与状态', '13-my-grades-review.png', () => snap(student, '13-my-grades-review.png'))
  await student.close()

  // 12 学生「我的成绩」390px 窄屏
  const mobile = await login('20230101', 390, 844)
  await mobile.getByRole('heading', { name: '课程成绩' }).waitFor()
  await capture('我的成绩 390px 窄屏', '12-my-grades-mobile-390.png', () => snap(mobile, '12-my-grades-mobile-390.png'))
  await mobile.close()

  // 14 顶栏通知面板
  const notif = await login('T0012')
  await notif.locator('.toast .close').evaluateAll(els => els.forEach(e => e.click())).catch(() => {})
  await notif.getByRole('button', { name: '通知' }).click()
  await notif.getByRole('dialog', { name: '通知列表' }).waitFor()
  await capture('顶栏通知面板', '14-teacher-home-notifications.png', () => snap(notif, '14-teacher-home-notifications.png', { closeToasts: false }))
  await notif.close()
} finally {
  if (browser) await browser.close()
  app.kill()
}
const failed = results.filter(([, kb]) => kb < 0)
console.log(`\nCAPTURED ${results.length - failed.length}/${results.length}`)
if (failed.length) process.exitCode = 1
