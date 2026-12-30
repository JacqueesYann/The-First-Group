import test from 'node:test'
import assert from 'node:assert/strict'
import { reconcile } from './src/services/review.js'

const rows = [null, 50, 60, 70, 80, 90].map((score, no) => ({ no, score, name: '学生' + no }))
test('保留零分及清空操作，跳过同值，隔离双方修改、移出及改名', () => {
  const edits = new Map(['0', '', '67', '71', '82', '95'].map((value, i) => [i, value]))
  const latest = rows.slice(0, 5).map(row => ({ ...row }))
  latest[2].score = 67
  latest[3].score = 75
  latest[4].name = '新姓名'
  const { retained, decisions } = reconcile(rows, edits, latest, false)
  assert.deepEqual([...retained], [[0, '0'], [1, '']])
  assert.deepEqual(decisions.map(d => [d.no, d.reason]), [[3, ''], [4, '姓名变更'], [5, '已移出']])
  assert.equal(decisions[0].server, 75)
})
test('已公布的批次不得自动重放', () => {
  const result = reconcile(rows, new Map([[0, '55']]), rows, true)
  assert.equal(result.retained.size, 0)
  assert.equal(result.decisions[0].reason, '已公布')
})

test('分数和备注独立合并，保留清空、同值去重和字段冲突', () => {
  const base = [{ no: 1, name: '甲', score: 80, remark: '原' }]
  const merge = (row, note, locked = false) => reconcile(base, new Map([[1, '81']]),
    [{ ...base[0], ...row }], locked, new Map([[1, note]]))
  assert.equal(merge({ score: 82 }, '').retainedRemarks.get(1), '')
  assert.equal(merge({ remark: '新' }, '新').decisions.length, 0)
  assert.equal(merge({ remark: '新' }, '本地').retained.get(1), '81')
  assert.deepEqual(merge({ score: 82, remark: '新' }, '本地').decisions.map(d => d.field), ['score', 'remark'])
  assert.equal(merge({}, '本地', true).decisions[1].reason, '已公布')
  assert.equal(merge({ name: '乙' }, '本地').decisions[1].reason, '姓名变更')
})

import { actionable, comparison, examSummary, queue, stage, suggestion } from './src/services/support.js'

test('角色及风险排序，筛选不改变来源顺序', () => {
  const base = { name:'数据结构', student_name:'张同学', class_name:'软件工程', semester_id:'2026-1', score:48, assessment:{risk:35} }
  const rows = [base, {...base,assessment:{risk:77}}, {...base,plan_text:'练习'}, {...base,plan_text:'练习',feedback:'收到'}]
  assert.deepEqual(queue(rows,false,'mine','软件'),[rows[3],rows[1],base])
  assert.deepEqual(queue(rows,true,'mine','张同学'),[rows[2]])
  assert.deepEqual(queue(rows,true,'all','未知课程'),[])
  assert.equal(stage({...rows[3],outcome:'已沟通'}),'closed')
  assert.equal(actionable({...rows[3],outcome:'已沟通'},false),false)
  assert.equal(rows[0],base)
})

test('复测以报名快照为基准，区分 0 分、未登记和同分', () => {
  assert.match(comparison({original_score:48,result_score:0}),/−48/)
  assert.match(comparison({original_score:0,result_score:70}),/\+70/)
  assert.match(comparison({original_score:0,result_score:0}),/持平/)
  assert.match(comparison({original_score:48,result_score:null}),/待录入/)
})

test('建议按分数、有效学期和复测结果区分，不把零分直接当作缺考', () => {
  const row = {name:'数学',score:0,exams:[],assessment:{termCount:1,trendSlope:-5}}
  assert.match(suggestion(row),/核对/)
  assert.doesNotMatch(suggestion(row),/缺考|下降/)
  assert.match(suggestion({...row,score:55}),/重做/)
  assert.match(suggestion({...row,score:45,assessment:{termCount:2,trendSlope:-5}}),/下降/)
  assert.match(suggestion({...row,exams:[{kind:'retake',result_score:80}]}),/巩固/)
})

test('复测统计以人次计，待录入不进入分母，筛选保留零分', () => {
  const exams = [{original_score:48,result_score:78},{original_score:50,result_score:0},{original_score:0,result_score:null}]
  const rows = [{exams, name:'计算机网络'}]
  assert.deepEqual(examSummary(rows),{completed:2,pending:1,passed:1,meanChange:-10})
  assert.equal(examSummary([{exams:exams.slice(2)}]).meanChange,null)
  assert.equal(queue(rows,false,'pending','网络').length,1)
  assert.equal(queue([{exams:exams.slice(1)}],false,'results','').length,1)
})
